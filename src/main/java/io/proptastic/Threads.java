package io.proptastic;

import io.proptastic.core.FirstSteps;
import io.proptastic.core.HowSure;
import io.proptastic.core.Interleaved;
import io.proptastic.core.Interleaving;
import io.proptastic.core.Plain;
import io.proptastic.core.Show;
import io.proptastic.core.Spans;
import io.proptastic.core.ThreadSteps;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * How steps run on threads: each try draws every thread's steps, then runs them on every schedule
 * with at most {@link #BOUND} preemptions, fewest first, up to {@link #MOST_SCHEDULES}. Each
 * schedule must end with every thread done, every invariant holding, and answers some order of the
 * steps, one at a time, gives ({@link Linearizer}). Only one thread runs at a time, and the
 * schedules come in a fixed order, so a seed gives the same runs and the same report every time.
 */
final class Threads<S> {
  /** The most preemptions a schedule makes. */
  static final int BOUND = 2;

  /** The most schedules a try runs. */
  static final int MOST_SCHEDULES = 1_000;

  /** The steps a part of a try takes on average: the first steps, and each thread's. */
  private static final double AVERAGE = 2;

  /** The most steps a part takes: the first steps, or a thread. */
  static final int LONGEST = 5;

  /** The most threads: every step of a try is a bit of a {@code long} while it's checked. */
  static final int MOST = 8;

  private final Script<S> script;
  private final int count;

  Threads(Script<S> script, int count) {
    if (count < 1 || count > MOST) {
      throw new IllegalArgumentException(
          Plain.format(".threads(n) takes 1 to %,d threads: %,d", MOST, count));
    }
    this.script = script;
    this.count = count;
  }

  /**
   * A try's steps, as drawn: the value steps on threads draw. The first are taken on one thread
   * before the threads start; then each thread takes its own.
   */
  record Run(List<Script.Drawn> first, List<List<Script.Drawn>> threads) {
    Run {
      first = List.copyOf(first);
      threads = threads.stream().map(List::copyOf).toList();
    }

    @Override
    public String toString() {
      return first.size()
          + " first, then "
          + threads.stream()
              .map(steps -> String.valueOf(steps.size()))
              .collect(Collectors.joining(" and ", "", " steps"));
    }
  }

  /**
   * The runs: steps drawn one after another, as a stateful run's are, each with the part it's in
   * drawn before it, 0 for the first steps, else its thread's number. So a shrink that lowers it to
   * 0 moves the step from its thread to before the threads, and a run shrinks to the fewest steps
   * on threads. Steps that draw from the state or from handles draw on a state the first steps are
   * taken on as they're drawn; a thread's are drawn on it too, and not taken.
   */
  Domain<Run> runs() {
    return Proptastic.domain(this::drawn);
  }

  private Run drawn(Source source) {
    var parts = new ArrayList<List<Script.Drawn>>();
    for (int part = 0; part <= count; part++) {
      parts.add(new ArrayList<>());
    }
    var drawing = script.drawsAsItGoes() ? new FirstDrawing(script.drawing()) : null;
    int steps = source.open(Spans.Label.STEPS);
    for (int drawn = 0; drawn < LONGEST * (count + 1); drawn++) {
      int flag = source.mark();
      if (!source.flag(another())) {
        break;
      }
      // a step's span is its flag, its part, its pick and its arguments, deleted as one
      int span = source.open(Spans.Label.STEP, flag);
      var part = (int) source.choice(count);
      var step = drawing == null ? script.draw(source) : drawing.draw(source, part == 0);
      source.close(span);
      placed(parts.get(part), step, part == 0 ? drawing : null);
    }
    source.close(steps);
    return new Run(parts.get(0), parts.subList(1, parts.size()));
  }

  /**
   * {@code step} at the end of its part, unless the part is full; a first step is taken on {@code
   * drawing}, when the steps draw as they're taken.
   */
  private void placed(List<Script.Drawn> part, Script.Drawn step, @Nullable FirstDrawing drawing) {
    if (part.size() < LONGEST) {
      part.add(step);
      if (drawing != null) {
        drawing.take(step);
      }
    }
  }

  /** How likely another step is, each time: {@link #AVERAGE} for each part on average. */
  private double another() {
    double steps = AVERAGE * (count + 1);
    return steps / (steps + 1);
  }

  /** The state the first steps are taken on as they're drawn, until one fails. */
  private final class FirstDrawing {
    private final Script.Drawing<S> drawing;
    private boolean failed;

    FirstDrawing(Script.Drawing<S> drawing) {
      this.drawing = drawing;
    }

    Script.Drawn draw(Source source, boolean first) {
      return script.draw(source, drawing, first);
    }

    void take(Script.Drawn drawn) {
      if (failed) {
        return;
      }
      try {
        script.takeAlone(drawn, drawing.state(), drawing.pool());
      } catch (Throwable thrown) {
        // its failure comes up when the run is played; the steps after it draw on the state it left
        failed = true;
      }
    }
  }

  /**
   * The run {@code .example(…)} pins: perhaps a {@code first(…)}, then a {@code thread(…)} for each
   * thread.
   */
  Run pinned(Object... pins) {
    var first = List.<Script.Drawn>of();
    var threads = pins;
    if (pins.length > 0 && pins[0] instanceof FirstSteps steps) {
      first = script.pinned(steps.steps().toArray()).steps();
      threads = java.util.Arrays.copyOfRange(pins, 1, pins.length);
    }
    if (threads.length != count) {
      throw new IllegalArgumentException(
          Plain.format(
              "an example of steps on %,d threads is %,d thread(…)s: %,d given",
              count, count, threads.length));
    }
    var pinned = new ArrayList<List<Script.Drawn>>();
    for (var thread : threads) {
      if (!(thread instanceof ThreadSteps steps)) {
        throw new IllegalArgumentException(
            "an example of steps on threads is a thread(…) for each, such as"
                + " thread(step(\"withdraw\", 60L)): "
                + thread);
      }
      pinned.add(script.pinned(steps.steps().toArray()).steps());
    }
    return new Run(first, pinned);
  }

  /** Runs {@code run} on every schedule within the bound, failing on the first that goes wrong. */
  void play(Run run) throws Throwable {
    play(run, new Searched());
  }

  /**
   * {@link #play(Run)}, telling {@code searched} what it searched. Each bound's search runs every
   * schedule within it, the fewer preemptions' among them, so a run that reaches the cap partway
   * through a bound has searched in full only the bound before it.
   */
  void play(Run run, Searched searched) throws Throwable {
    var checked = new HashSet<String>();
    int schedules = 0;
    var full = Searched.Run.NONE;
    for (int bound = 0; bound <= BOUND; bound++) {
      var explorer = new Explorer(bound);
      int inBound = 0;
      do {
        if (++schedules > MOST_SCHEDULES) {
          searched.add(full.bound() < 0 ? new Searched.Run(-1, inBound) : full);
          return;
        }
        var result = new Schedule<>(script, run, explorer).run();
        if (result.overBudget()) {
          searched.overBudget();
        }
        judge(run, result, checked);
        inBound++;
      } while (explorer.next());
      full = new Searched.Run(bound, inBound);
    }
    searched.add(full);
  }

  /**
   * {@code passed on 2 threads, 100 runs (every schedule with up to 2 preemptions: 4,812) · no
   * deadlock · held "…" · each fits an order of its steps, one at a time}: what a pass searched and
   * checked, then how sure it is of runs drawn as these were.
   */
  String claim(Searched searched, int passed) {
    var checks = new ArrayList<String>();
    checks.add("no deadlock");
    var invariants = script.invariants();
    if (!invariants.isEmpty()) {
      checks.add(
          "held "
              + invariants.stream()
                  .map(invariant -> Show.quoted(invariant.name()))
                  .collect(Collectors.joining(", ")));
    }
    checks.add("each fits an order of its steps, one at a time");
    var claim =
        Plain.format(
            "passed on %,d %s, %,d %s (%s) · %s",
            count,
            count == 1 ? "thread" : "threads",
            searched.runs(),
            searched.runs() == 1 ? "run" : "runs",
            searched.said(),
            String.join(" · ", checks));
    return claim + HowSure.told(passed, HowSure.Unit.THREADED_RUNS) + searched.warning();
  }

  private void judge(Run run, Schedule.Result<S> result, Set<String> checked) throws Throwable {
    var trace = interleaving(run, result);
    var ended = result.ended();
    if (ended != null) {
      throw failure(ended, trace);
    }
    holds(result.state(), trace);
    var linearizer = new Linearizer<>(script, run.first(), result.calls(), result.state());
    if (checked.add(history(result.calls(), linearizer))) {
      var closest = linearizer.check();
      if (closest.isPresent()) {
        // Keyed by the invariant when, one at a time, a step that answered as on its thread broke
        // it: the bug is the invariant's, as when the end state breaks it, so shrinking may take
        // away the steps after it that hid it from the end state.
        var invariant = closest.get().invariant();
        var bug = invariant != null ? "invariant " + invariant : "no order";
        throw new Interleaved(noOrder(linearizer, closest.get()), bug, trace);
      }
    }
  }

  /** The failure for a schedule that ended before every thread was done. */
  private static Throwable failure(Schedule.Ended ended, Interleaving trace) {
    var cause = ended.cause();
    if (cause != null && "error".equals(ended.bug())) {
      return cause;
    }
    return cause != null
        ? new Interleaved(ended.message(), cause, trace)
        : new Interleaved(ended.message(), String.valueOf(ended.bug()), trace);
  }

  /** Every invariant, on the state the threads left. */
  private void holds(S state, Interleaving trace) {
    for (var invariant : script.invariants()) {
      if (!invariant.holds().holds(state)) {
        throw new Interleaved(
            Plain.format(
                "invariant %s broke after the threads' steps", Show.quoted(invariant.name())),
            "invariant " + invariant.name(),
            trace);
      }
    }
  }

  /** What makes two schedules' checks the same: when each call started and ended, and how. */
  private static String history(List<Schedule.Call> calls, Linearizer<?> linearizer) {
    return calls.stream()
            .map(
                call ->
                    Plain.format(
                        "%d:%d-%d=%s", call.thread(), call.start(), call.end(), call.outcome()))
            .collect(Collectors.joining(" "))
        + " | "
        + linearizer.shared().orElse("");
  }

  /**
   * {@code no order of the threads' steps, one at a time, gives what they saw}, then the closest
   * order, and what the thread saw where it stopped fitting.
   */
  private String noOrder(Linearizer<S> linearizer, Linearizer.Closest closest) {
    var lines = new ArrayList<String>();
    lines.add("no order of the threads' steps, one at a time, gives what they saw");
    var fitted = new ArrayList<>(closest.fitted());
    var call = closest.call();
    if (call != null) {
      var step = Show.anywhere().value(linearizer.shown(call));
      fitted.add(step + " → " + closest.got());
      lines.add("  one at a time: " + String.join(", ", fitted));
      lines.add(Plain.format("  thread %d saw:  %s", call.thread() + 1, linearizer.said(call)));
    } else {
      lines.add("  one at a time:      " + String.join(", ", fitted));
      lines.add("  the state ends as:  " + closest.got());
      lines.add("  the threads left:   " + linearizer.shared().orElse(""));
    }
    return String.join("\n", lines);
  }

  private Interleaving interleaving(Run run, Schedule.Result<S> result) {
    var steps =
        run.threads().stream().map(thread -> thread.stream().map(script::step).toList()).toList();
    return new Interleaving(result.events(), steps, script.records(), result.first());
  }
}
