package io.proptastic;

import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.EvalBenchmark.Task;
import io.proptastic.EvalBenchmark.Way;
import io.proptastic.EvalMoves.Closer;
import io.proptastic.EvalTreesDrawn.Replayed;
import io.proptastic.core.Choices;
import io.proptastic.core.Settings;
import io.proptastic.core.Shrinker;
import io.proptastic.core.Spans;
import io.proptastic.core.TypedChoices;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.SplittableRandom;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/// Shrinks the failures of `program`'s tasks, their inputs drawn by `way`, as the runner shrinks
/// one, and says how far each ends from the smallest.
record EvalShrinks<I extends EvalDistance.Labels>(EvalBenchmark<I> program, Way way) {
  /// How many seeds a person who measures asks for, or null every day.
  static final @Nullable String MEASURING = System.getenv("PROPTASTIC_CHALLENGE_SEEDS");

  /// How many tries look for a failure: a red-black tree drawn by its type is seldom valid.
  private static final int TRIES = 100_000;

  /// How many seeds have to find nothing before a task's other seeds aren't tried.
  private static final int HOPELESS = 3;

  /// What [Runner] mixes into a run's seed, so one seed draws streams here unlike any other use's.
  private static final long STREAM = 0x12E7177L;

  /// Where a shrink stopped.
  enum Verdict {
    SMALLEST("Smallest"),
    /// Short of choices that are simpler, as the shrinker orders them, and draw a smallest one.
    EARLY("Early"),
    /// At choices simpler than any that draw a smallest one.
    DRAWING("Drawing");

    private final String said;

    Verdict(String said) {
      this.said = said;
    }

    @Override
    public String toString() {
      return said;
    }
  }

  /// One failure found and shrunk, and how many times shrinking ran the property.
  record Ended<I>(I before, I after, TypedChoices choices, int runs) {}

  /// How one failure's shrink compares with the smallest failures: how far it is from the printed
  /// answer, or the first of the smallest, and from the nearest of them, each before and after; and
  /// the simplest choices that draw a smallest failure, if any do.
  record Score(Apart printed, Apart nearest, Verdict verdict, @Nullable TypedChoices simplest) {}

  /// A distance before shrinking and after.
  private record Apart(int before, int after) {
    @Override
    public String toString() {
      return before + "\t" + after;
    }
  }

  /// Shrinks every task from as many seeds as a person who measures asks for, each printed; else
  /// the few failures Rust's everyday run finds, `least` of which must end at a smallest one, as
  /// they do in Rust.
  void measure(int least) {
    if (MEASURING != null) {
      measured(Integer.parseInt(MEASURING));
      return;
    }
    long reached = everyday().stream().filter(this::endsSmallest).count();
    assertThat(reached).as("tasks that ended at a smallest failure").isGreaterThanOrEqualTo(least);
  }

  /// A task, and choices that draw a failure of it.
  private record Start<I>(Task<I> task, TypedChoices choices) {}

  /// The failure Rust's everyday run finds from seed 1 for each of the tasks it samples, as the two
  /// editions draw different inputs from one seed: so this holds Java to where Rust ends from the
  /// same failures.
  private List<Start<I>> everyday() {
    var tasks = new HashMap<String, Task<I>>();
    program.tasks().forEach(task -> tasks.put(task.name(), task));
    return EvalBenchmark.lines("everyday.txt").stream()
        .map(line -> line.split("\t", 5))
        .filter(words -> words[0].equals(program.name()) && words[1].equals(way + ""))
        .map(words ->
            new Start<>(
                Objects.requireNonNull(tasks.get(words[2] + " " + words[3])),
                TypedChoices.parse(words[4])))
        .toList();
  }

  private boolean endsSmallest(Start<I> start) {
    var trial = new Trial(start.task);
    assertThat(trial.ran(Choices.replay(start.choices)).failed()).as(start.task.name()).isTrue();
    return answers(start.task).contains(trial.shrunk(start.choices).after);
  }

  /// Every task's shrinks, or, with `PROPTASTIC_CHALLENGE_PART=2/4`, those of the second of each
  /// four, so four processes share them.
  private void measured(int seeds) {
    var part = System.getenv().getOrDefault("PROPTASTIC_CHALLENGE_PART", "1/1").split("/", 2);
    var tasks = program.tasks();
    for (int at = Integer.parseInt(part[0]) - 1;
        at < tasks.size();
        at += Integer.parseInt(part[1])) {
      print(tasks.get(at), seeds);
    }
  }

  /// The smallest failures of `task`, the printed one first; none where neither the paper nor we
  /// know one that fails.
  List<I> answers(Task<I> task) {
    var ours = program.ours(task);
    var printed = task.printed();
    if (printed == null || !ours.isEmpty()) {
      return ours;
    }
    var smallest = program.smallest(task, program.size(printed));
    if (!smallest.contains(printed)) {
      return smallest;
    }
    var others = smallest.stream().filter(input -> !input.equals(printed));
    return Stream.concat(Stream.of(printed), others).toList();
  }

  /// Prints a line for each seed's shrink of `task`, and for a miss a second one.
  private void print(Task<I> task, int seeds) {
    var smallest = answers(task);
    int unsolved = 0;
    // What would have taken each end further, the same however it was reached.
    var further = new HashMap<I, Closer>();
    for (int seed = 1; seed <= seeds; seed++) {
      if (seed > HOPELESS && unsolved == seed - 1) {
        return;
      }
      var place =
          String.join(
              "\t", List.of(program.name(), way + "", task.property(), task.bug(), seed + ""));
      var ended = ended(task, seed);
      if (ended == null) {
        unsolved++;
        System.out.println(place + "\tUnsolved");
        continue;
      }
      var score = smallest.isEmpty() ? null : scored(ended, smallest);
      System.out.println(place + "\t" + line(ended, score));
      if (score != null && score.verdict != Verdict.SMALLEST) {
        var closer = further.computeIfAbsent(ended.after, after -> nextMove(task, ended));
        System.out.println(place + "\tFurther\t" + closer);
      }
    }
  }

  /// What a measured task says: the verdict, how far from the printed answer before and after, how
  /// far from the nearest smallest before and after, the runs, the input before and after, and the
  /// choices it ended at, then the simplest that draw a smallest failure.
  static String line(Ended<?> ended, @Nullable Score score) {
    var shrink =
        String.join(
            "\t",
            List.of(ended.runs + "", ended.before + "", ended.after + "", ended.choices.text()));
    if (score == null) {
      return "Unknown\t\t\t\t\t" + shrink + "\t";
    }
    var simplest = score.simplest == null ? "" : score.simplest.text();
    return String.join(
        "\t",
        List.of(score.verdict + "", score.printed + "", score.nearest + "", shrink, simplest));
  }

  Score scored(Ended<I> ended, List<I> smallest) {
    var simplest =
        smallest.stream()
            .map(input -> program.choicesOf(way, input))
            .filter(Objects::nonNull)
            .min(TypedChoices::shortlex)
            .orElse(null);
    var verdict = Verdict.DRAWING;
    if (smallest.contains(ended.after)) {
      verdict = Verdict.SMALLEST;
    } else if (simplest != null && simplest.smallerThan(ended.choices)) {
      verdict = Verdict.EARLY;
    }
    return new Score(
        apart(ended, smallest.subList(0, 1)), apart(ended, smallest), verdict, simplest);
  }

  /// How far `ended` is from the nearest of `smallest`.
  private Apart apart(Ended<I> ended, List<I> smallest) {
    return new Apart(nearest(ended.before, smallest), nearest(ended.after, smallest));
  }

  private int nearest(I input, List<I> smallest) {
    return smallest.stream().mapToInt(one -> EvalDistance.between(input, one)).min().orElseThrow();
  }

  /// What would have taken a shrink that stopped at `ended`'s choices further.
  private Closer nextMove(Task<I> task, Ended<I> ended) {
    var domain = program.inputs(way, task);
    return EvalMoves.closer(
        ended.choices.values(),
        candidate -> {
          var drawn = Replayed.of(domain, candidate);
          return drawn.choices().smallerThan(ended.choices) && program.fails(task, drawn.value());
        });
  }

  /// The first failure of `task` from `seed`, and what it shrank to, or null if no try fails: found
  /// and shrunk as a run does, but with its choices kept.
  @Nullable Ended<I> ended(Task<I> task, long seed) {
    var trial = new Trial(task);
    var random = new SplittableRandom(streamSeed(seed, task.name()));
    for (int each = 0; each < TRIES; each++) {
      var ran = trial.ran(Choices.random(random.split()));
      if (ran.failed()) {
        return trial.shrunk(Objects.requireNonNull(ran.drawn()));
      }
    }
    return null;
  }

  /// The seed of the stream a run from `seed` draws its tries from, for a property called `name`,
  /// as Rust's runner makes it.
  static long streamSeed(long seed, String name) {
    long hash = 0xCBF2_9CE4_8422_2325L;
    for (byte each : name.getBytes(StandardCharsets.UTF_8)) {
      hash = (hash ^ (each & 0xFF)) * 0x0100_0000_01B3L;
    }
    return Runner.mixed(Runner.mixed(seed ^ STREAM) + hash);
  }

  /// `task`'s property, run on what choices draw.
  final class Trial {
    private final Task<I> task;
    private final Domain<I> domain;
    private int runs;

    Trial(Task<I> task) {
      this.task = task;
      this.domain = program.inputs(way, task);
    }

    Shrinker.Ran ran(Choices choices) {
      runs++;
      var input = new Source(choices).draw(Spans.Label.DRAW, domain);
      return new Shrinker.Ran(choices.drawn(), program.fails(task, input));
    }

    /// The failure `found` draws, and what it shrinks to.
    Ended<I> shrunk(TypedChoices found) {
      // Replayed keeping each draw's span, which a random try doesn't, for the shrinker.
      var start = Objects.requireNonNull(ran(Choices.spanned(found)).drawn());
      runs = 0;
      var result =
          Shrinker.shrinkRelated(start, Shrinker.Test.replaying(this::ran), Settings.SHRINK_BUDGET);
      var after = Replayed.of(domain, result.choices());
      return new Ended<>(Replayed.of(domain, found).value(), after.value(), after.choices(), runs);
    }
  }

  /// The tasks whose printed answer isn't the smallest failure, each with why: it passes, or
  /// something smaller fails.
  static <I extends EvalDistance.Labels> List<String> differing(EvalBenchmark<I> program) {
    var differ = new ArrayList<String>();
    for (var task : program.tasks()) {
      var printed = task.printed();
      if (printed == null) {
        continue;
      }
      var name = task.name() + ": " + printed;
      if (program.holds(task, printed)) {
        differ.add(name + " passes");
        continue;
      }
      var first = program.smallest(task, program.size(printed)).get(0);
      if (program.size(first) < program.size(printed)) {
        differ.add(name + " isn't the smallest: " + first);
      }
    }
    return differ;
  }
}
