package io.proptastic.core;

import io.proptastic.Internal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * What steps run on threads did, in the order they did it: a column for each thread, its steps
 * numbered, time going down, and under each step the locks it took or waited for and its answer.
 * The columns side by side are the interleaving; read down one, they're that thread's steps.
 *
 * <pre>
 * thread 1                         thread 2
 * 1. move("London", "NewYork", 1)
 *      locks "London"
 *                                  1. move("NewYork", "London", 1)
 *                                       locks "NewYork"
 *      waits for "NewYork"
 *                                       waits for "London"
 * </pre>
 *
 * @param events what happened, in order
 * @param threads each thread's steps, as its pin replays them
 * @param asItself whether a step is printed and pinned as its record, a record step's, rather than
 *     as its name and arguments
 * @param first the steps taken on one thread before the threads started, as their pin replays them
 * @param locks how many locks and monitors the schedule named: with one, each column names it the
 *     first time it holds it, and after that it can only be that one
 */
@Internal
public record Interleaving(
    List<Event> events, List<List<Step>> threads, boolean asItself, List<Step> first, int locks)
    implements Played {
  /** Between one column and the next. */
  private static final String GAP = "   ";

  /** A detail, a lock taken or waited for, under its step's text. */
  private static final String DETAIL = "     ";

  /** An answer, under its step's text. */
  private static final String ANSWER = "   ";

  /** Copies each list, so what's printed can't change once it's made. */
  public Interleaving {
    events = List.copyOf(events);
    threads = threads.stream().map(List::copyOf).toList();
    first = List.copyOf(first);
  }

  /** With no steps before the threads, naming every lock it holds. */
  public Interleaving(List<Event> events, List<List<Step>> threads, boolean asItself) {
    this(events, threads, asItself, List.of(), 0);
  }

  /**
   * One thing a thread did: started its {@code number}th step, {@code step}; or, with no step, a
   * detail of the step it's in, {@code locks "London"}, or its answer, {@code → true}.
   *
   * @param thread which thread, from 0
   * @param number the step's number in its thread, from 1, for a step
   * @param step the step it started, or none for a detail or an answer
   * @param text the detail or answer, or empty for a step
   * @param held for a lock taken or let go, which and how; else none
   */
  @Internal
  public record Event(
      int thread, int number, @Nullable Step step, String text, @Nullable Held held) {
    /** The thread started its {@code number}th step. */
    public static Event started(int thread, int number, Step step) {
      return new Event(thread, number, step, "", null);
    }

    /** A detail of the step the thread is in: {@code waits for "London"}. */
    public static Event detail(int thread, String text) {
      return new Event(thread, 0, null, DETAIL + text, null);
    }

    /** The thread took {@code lock}, or, {@code verb} {@code unlocks}, let it go. */
    public static Event held(int thread, String verb, String lock) {
      return new Event(thread, 0, null, DETAIL + verb + " " + lock, new Held(verb, lock));
    }

    /** What the thread's step answered: {@code → true}. */
    public static Event answered(int thread, String text) {
      return new Event(thread, 0, null, ANSWER + "→ " + text, null);
    }
  }

  /**
   * A lock taken or let go: {@code verb} says which, "locks" or "unlocks", and {@code lock} is its
   * name as the schedule shows it.
   */
  @Internal
  public record Held(String verb, String lock) {}

  @Override
  public String steps(Show show) {
    var events = Holds.compacted(this.events, locks == 1);
    var cells = events.stream().map(event -> cell(event, show)).toList();
    var widths = new int[threads.size()];
    for (int thread = 0; thread < widths.length; thread++) {
      widths[thread] = header(thread).length();
    }
    for (int i = 0; i < cells.size(); i++) {
      int thread = events.get(i).thread();
      widths[thread] = Math.max(widths[thread], cells.get(i).length());
    }
    var lines = new ArrayList<String>(firstLines(show));
    if (!first.isEmpty() && events.isEmpty()) {
      // every step went before the threads: no column has anything to show
      return String.join("\n", lines);
    }
    lines.add(headers(widths));
    for (int i = 0; i < cells.size(); i++) {
      lines.add(indent(widths, events.get(i).thread()) + cells.get(i));
    }
    return String.join("\n", lines);
  }

  /** {@code first}, then the steps before the threads, numbered: none when there are none. */
  private List<String> firstLines(Show show) {
    var lines = new ArrayList<String>();
    if (!first.isEmpty()) {
      lines.add("first");
      for (int i = 0; i < first.size(); i++) {
        lines.add((i + 1) + ". " + show.value(shown(List.of(first.get(i))).get(0)));
      }
    }
    return lines;
  }

  @Override
  public boolean byName() {
    return !asItself && everyStep().anyMatch(step -> !step.typed());
  }

  @Override
  public Optional<String> imports() {
    return asItself
        ? Optional.empty()
        : everyStep().flatMap(step -> step.imports().stream()).findFirst();
  }

  /** The steps before the threads, then each thread's. */
  private java.util.stream.Stream<Step> everyStep() {
    return java.util.stream.Stream.concat(first.stream(), threads.stream().flatMap(List::stream));
  }

  @Override
  public Optional<String> pin(Show show, int width) {
    var pinned = new ArrayList<Object>();
    if (!first.isEmpty()) {
      pinned.add(new FirstSteps(shown(first)));
    }
    threads.forEach(steps -> pinned.add(new ThreadSteps(shown(steps))));
    return show.example(pinned.toArray(), width);
  }

  /** A thread's steps as they're pinned: each a step, or a record step's record. */
  private List<Object> shown(List<Step> steps) {
    return steps.stream().map(step -> asItself ? step.arguments().get(0) : (Object) step).toList();
  }

  private String cell(Event event, Show show) {
    var step = event.step();
    if (step == null) {
      return event.text();
    }
    return event.number() + ". " + show.value(asItself ? step.arguments().get(0) : step);
  }

  private static String header(int thread) {
    return "thread " + (thread + 1);
  }

  private static String headers(int[] widths) {
    var line = new StringBuilder();
    for (int thread = 0; thread < widths.length; thread++) {
      var header = header(thread);
      line.append(header);
      if (thread < widths.length - 1) {
        line.append(" ".repeat(widths[thread] - header.length())).append(GAP);
      }
    }
    return line.toString();
  }

  /** The spaces before a cell in {@code thread}'s column. */
  private static String indent(int[] widths, int thread) {
    int columns = 0;
    for (int before = 0; before < thread; before++) {
      columns += widths[before] + GAP.length();
    }
    return " ".repeat(columns);
  }
}
