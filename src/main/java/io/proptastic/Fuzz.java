package io.proptastic;

import io.proptastic.core.Choices;
import io.proptastic.core.TypedChoices;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * A coverage-guided search, in place of a property's random tries (decision 69). Each input is a
 * kept one's choices changed, or every so often a fresh random draw; an input that reaches a
 * feature none reached before is kept, whether a filter let it through or not, so the search climbs
 * into the code. It runs until its time is up, it's stopped, or an input fails.
 */
final class Fuzz {
  /** One input in sixteen is drawn afresh, so the search keeps the random tries' reach. */
  private static final int FRESH = 16;

  private static final long SECOND = 1_000_000_000L;

  /** A search's time when only its count ends it: about 73 years, past any search's reach. */
  private static final long UNTIMED = Long.MAX_VALUE / 4;

  /** How a search ended: the input that failed, if one did, and its last progress. */
  record Outcome(Runner.@Nullable Attempt failed, Fuzzing.Progress progress) {}

  private final Function<Choices, Runner.Attempt> attempt;
  private final Fuzzing.Plan plan;
  private final SplittableRandom random;
  private final Features features = new Features();
  private final Dictionary dictionary = new Dictionary();
  private final List<TypedChoices> kept = new ArrayList<>();

  /** How many features each kept input was the first to reach, in the order they were kept. */
  private final List<Integer> reached = new ArrayList<>();

  private long tries;
  private long valid;

  Fuzz(Function<Choices, Runner.Attempt> attempt, Fuzzing.Plan plan) {
    this.attempt = attempt;
    this.plan = plan;
    this.random = new SplittableRandom(plan.seed());
  }

  /**
   * Searches from {@code seeds}, the corpus's entries, until it ends: its time is up, its count of
   * tries is reached, it's stopped, or an input fails. The seeds count as tries.
   */
  Outcome search(List<TypedChoices> seeds) {
    long deadline = System.nanoTime() + (plan.timed() ? plan.budget().toNanos() : UNTIMED);
    long report = System.nanoTime() + SECOND;
    var first = replayed(seeds);
    if (first != null) {
      return new Outcome(first, progress());
    }
    while (!Fuzzing.stopping() && System.nanoTime() - deadline < 0) {
      if (plan.counted(tries)) {
        break;
      }
      var failed = run(next());
      if (failed != null) {
        return new Outcome(failed, progress());
      }
      if (System.nanoTime() - report > 0) {
        plan.progress().accept(progress());
        report = System.nanoTime() + SECOND;
      }
    }
    return new Outcome(null, progress());
  }

  /** Runs each of {@code seeds} until the count is reached: the attempt that failed, if one did. */
  private Runner.@Nullable Attempt replayed(List<TypedChoices> seeds) {
    for (var seed : seeds) {
      if (plan.counted(tries)) {
        break;
      }
      var failed = run(Choices.replay(seed));
      if (failed != null) {
        return failed;
      }
    }
    return null;
  }

  /** A kept input changed, or every so often, or before any is kept, a fresh one. */
  private Choices next() {
    if (kept.isEmpty() || tries % FRESH == 0) {
      return Choices.random(random.split());
    }
    // the newer an input, the likelier: what was kept last is where the search last got further
    double skew = random.nextDouble();
    int at = kept.size() - 1 - (int) (kept.size() * skew * skew);
    var mutated = Mutations.mutated(random, kept.get(at), kept);
    // one in three takes a value the code compared with
    if (!dictionary.isEmpty() && random.nextInt(3) == 0) {
      mutated = dictionary.into(random, mutated);
    }
    return Choices.replay(mutated);
  }

  /** Runs one input; the attempt if it failed, else null, keeping it if it reached anything new. */
  private Runner.@Nullable Attempt run(Choices choices) {
    Probes.clear();
    Compares.keep(true);
    Fuzzing.running(choices);
    var tried = attempt.apply(choices);
    Fuzzing.running(null);
    dictionary.add(Compares.numbers(), Compares.texts());
    Compares.keep(false);
    tries++;
    if (tried.failed()) {
      return tried;
    }
    valid += tried.discarded() ? 0 : 1;
    int before = features.count();
    if (features.add(Probes.live())) {
      kept.add(tried.drawn());
      reached.add(features.count() - before);
    }
    return null;
  }

  /** The inputs kept, in the order they were. */
  java.util.List<TypedChoices> kept() {
    return java.util.List.copyOf(kept);
  }

  /** How many features each of {@link #kept} was the first to reach, in the same order. */
  java.util.List<Integer> reached() {
    return java.util.List.copyOf(reached);
  }

  Fuzzing.Progress progress() {
    return new Fuzzing.Progress(
        tries, valid, kept.size(), features.count(), features.edges(), Probes.added());
  }
}
