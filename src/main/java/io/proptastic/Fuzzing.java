package io.proptastic;

import java.time.Duration;
import java.util.Optional;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;

/**
 * Where a coverage-guided search is armed, for fuzz's worker (decision 68): the worker arms one for
 * a property, then runs the property's test; when its {@code check} runs, it searches in place of
 * its random tries, until its time is up, it finds a counterexample, or it's stopped. Nothing else
 * arms one, so a run is as it always was.
 */
public final class Fuzzing {
  private Fuzzing() {}

  /**
   * A search to run: for {@code property}, the manifest's id ({@code class#signature}), or the next
   * property to run when null; from {@code seed}; for {@code budget}; telling {@code progress} how
   * it's going about once a second.
   */
  public record Plan(
      @Nullable String property, long seed, Duration budget, Consumer<Progress> progress) {}

  /**
   * How a search is going: tries run, those no filter or assumption rejected, inputs kept, the
   * features they reached (an edge at a hit count's bucket), the edges reached, and the edges the
   * agent's probes have loaded so far.
   */
  public record Progress(
      long tries, long valid, int kept, int features, int edgesReached, long edgesLoaded) {}

  /** How a search ended: its last progress, and whether it found a counterexample. */
  public record Result(Progress progress, boolean found) {}

  private static volatile @Nullable Plan armed;
  private static volatile @Nullable Result last;
  private static volatile boolean stopping;

  /** Arms {@code plan} for the next {@code check} of its property. */
  public static void arm(Plan plan) {
    last = null;
    stopping = false;
    armed = plan;
  }

  /** Ends the running search early, as Ctrl-C does: it ends as if its time were up. */
  public static void stop() {
    stopping = true;
  }

  /** How the last search ended, once it has. */
  public static Optional<Result> result() {
    return Optional.ofNullable(last);
  }

  /** The plan armed for {@code property}, taken, if one is. */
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
