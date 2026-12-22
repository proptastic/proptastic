package io.proptastic;

import io.proptastic.core.Choices;
import io.proptastic.core.Corpus;
import io.proptastic.core.TypedChoices;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;

/// Where a coverage-guided search is armed, for fuzz's worker (decision 69): the worker arms one
/// for a property, then runs the property's test; when its `check` runs, it searches in place of
/// its random tries, until its time is up, it finds a counterexample, or it's stopped. Nothing else
/// arms one, so a run is as it always was.
@Internal
public final class Fuzzing {
  private Fuzzing() {}

  /// A search to run: for `property`, the manifest's id (`class#signature`), or the next property
  /// to run when null; from `seed`; for `budget`, and at most `tries` tries when that's above 0, a
  /// budget of zero beside them no time limit (decision 169); telling `progress` how it's going
  /// about once a second; starting from the inputs `from`.
  public record Plan(
      @Nullable String property,
      long seed,
      Duration budget,
      long tries,
      Consumer<Progress> progress,
      List<TypedChoices> from) {
    /// Copies `from`, so the plan can't change once it's made.
    public Plan {
      from = List.copyOf(from);
    }

    /// A plan for `budget` alone that starts from the property's corpus alone.
    public Plan(
        @Nullable String property, long seed, Duration budget, Consumer<Progress> progress) {
      this(property, seed, budget, 0, progress, List.of());
    }

    /// Whether the search's time is limited: always, but for a count with a budget of zero.
    boolean timed() {
      return tries <= 0 || !budget.isZero();
    }

    /// Whether `tried` tries reach the count, if there is one.
    boolean counted(long tried) {
      return tries > 0 && tried >= tries;
    }

    /// Whether the input a search failed on, `drawn` on its try `tried`, is one of the corpus's
    /// `entries`, so fuzz says a failure it recorded before isn't new: the entries run right after
    /// `from`, the inputs the last search kept, which may hold the same one.
    boolean known(List<Corpus.Entry> entries, long tried, TypedChoices drawn) {
      long before = from.size();
      return (tried > before && tried <= before + entries.size())
          || entries.stream().anyMatch(entry -> entry.choices().equals(drawn));
    }
  }

  /// How a search is going: tries run, those no filter or assumption rejected, inputs kept, the
  /// features they reached (an edge at a hit count's bucket), the edges reached, and the edges the
  /// agent's probes have loaded so far.
  public record Progress(
      long tries, long valid, int kept, int features, int edgesReached, long edgesLoaded) {}

  /// How a search ended: its last progress, whether it found a counterexample, the id the store
  /// saved it under, when it was saved, the inputs it kept, and how many features each was the
  /// first to reach, which says which to drop first past the cap (decision 99).
  public record Result(
      Progress progress,
      boolean found,
      @Nullable String counterexample,
      List<TypedChoices> kept,
      List<Integer> reached) {
    /// Copies the lists, and refuses a count of features that isn't one per input kept.
    public Result {
      kept = List.copyOf(kept);
      reached = List.copyOf(reached);
      if (reached.size() != kept.size()) {
        throw new IllegalArgumentException("a count of features for each input kept");
      }
    }
  }

  /// The input a search is running, and since when, for a watchdog to name one that hangs.
  public record Running(TypedChoices drawn, long sinceNanos) {}

  private static volatile @Nullable Choices running;
  private static volatile long runningSince;

  /// The input running now, its choices drawn so far, if a search is running one.
  public static Optional<Running> running() {
    var choices = running;
    return choices == null
        ? Optional.empty()
        : Optional.of(new Running(choices.drawn(), runningSince));
  }

  static void running(@Nullable Choices choices) {
    runningSince = System.nanoTime();
    running = choices;
  }

  private static volatile @Nullable Plan armed;
  private static volatile @Nullable Result last;
  private static volatile boolean stopping;

  /// Arms `plan` for the next `check` of its property.
  public static void arm(Plan plan) {
    last = null;
    stopping = false;
    armed = plan;
  }

  /// Takes back a plan whose property didn't run, so no other property takes it.
  public static void disarm() {
    armed = null;
  }

  /// Ends the running search early, as Ctrl-C does: it ends as if its time were up.
  public static void stop() {
    stopping = true;
  }

  /// How the last search ended, once it has.
  public static Optional<Result> result() {
    return Optional.ofNullable(last);
  }

  /// The plan armed for `property`, taken, if one is.
  static Optional<Plan> take(String property) {
    var plan = armed;
    if (plan == null || (plan.property() != null && !property.equals(plan.property()))) {
      return Optional.empty();
    }
    armed = null;
    return Optional.of(plan);
  }

  static boolean stopping() {
    return stopping;
  }

  static void ended(Result result) {
    last = result;
  }
}
