package io.proptastic;

import io.proptastic.core.Plain;
import io.proptastic.core.Report;
import io.proptastic.core.Report.Fact;
import io.proptastic.core.Settings;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/// Health checks over a run's first {@value #WINDOW} random draws (decision 46): whether its
/// domains draw what the check can use, before the tries are spent. `filter`: more than 3 in 4
/// draws discarded, by a filter or an assumption. `large`: more than 1 in 4 draws taking over
/// {@value #LARGE} choices. Both fail the run, as the same seed draws the same again. `slow`:
/// drawing, not checking, took over a second; only a warning, as the same draws take longer on a
/// busier machine, and a failure that comes and goes is worse than none. `nondeterministic`, the
/// same choices run again giving another outcome, only warns too ([Determinism]). `.allow(name,
/// why)` says why one is fine, and it isn't checked.
final class Health {
  /// The checks, by the names `.allow` takes.
  static final List<String> CHECKS = List.of("filter", "large", "slow", Determinism.CHECK);

  /// How many random draws the checks look at.
  static final int WINDOW = 100;

  /// The fewest draws judged, when a run draws fewer than the window.
  static final int FEWEST = 20;

  /// A draw of more choices than this is large.
  static final int LARGE = 10_000;

  /// Drawing the window's values for longer than this is slow.
  static final long SLOW_NANOS = 1_000_000_000L;

  /// What to do about a draw that's too large, or too slow.
  private static final String BOUND =
      "bound the sizes: .ofSize(atMost(…)), .ofLength(atMost(…)) or averageSize(…)";

  private final Map<String, String> allowed;
  private int draws;
  private int discarded;
  private int large;
  private long drawing;
  private long filterDrew;
  private long filterRejected;
  private boolean judged;

  Health(Map<String, String> allowed) {
    this.allowed = allowed;
  }

  /// Refuses a name that isn't one of the checks.
  static void named(String check) {
    if (!CHECKS.contains(check)) {
      throw new IllegalArgumentException(
          "allow() names a health check, one of " + CHECKS + ", not " + check);
    }
  }

  /// One random draw: how many choices it took, whether it was discarded, and what `drawing` says:
  /// the nanoseconds drawing took, the values filters drew and those they rejected.
  void count(int choices, boolean wasDiscarded, long[] drawn) {
    if (judged) {
      return;
    }
    draws++;
    discarded += wasDiscarded ? 1 : 0;
    large += choices > LARGE ? 1 : 0;
    drawing += drawn[0];
    filterDrew += drawn[1];
    filterRejected += drawn[2];
  }

  /// Whether the checks still wait to be judged, past the fewest draws they're judged on.
  boolean waiting() {
    return !judged && draws >= FEWEST;
  }

  /// Whether the window is full, so the checks can be judged.
  boolean full() {
    return !judged && draws >= WINDOW;
  }

  /// The checks failed, as facts, on the draws there were: asked once, when the window is full or
  /// the tries are done and the checks are [waiting][#waiting()].
  List<Fact> judge() {
    judged = true;
    var failed = new ArrayList<Fact>();
    if (!allowed.containsKey("filter")) {
      filter().ifPresent(failed::add);
    }
    if (large * 4 > draws && !allowed.containsKey("large")) {
      failed.add(
          new Fact(
              "large",
              Plain.format(
                  "%,d of the first %,d draws took over %,d choices each, over 1 in 4",
                  large, draws, LARGE)));
    }
    return failed;
  }

  /// More than 3 in 4 draws discarded, or more than 3 in 4 of the values filters drew rejected:
  /// either way, most of what's drawn is thrown away.
  private Optional<Fact> filter() {
    if (discarded * 4 > draws * 3) {
      return Optional.of(
          new Fact(
              "filter",
              Plain.format(
                  "%,d of the first %,d tries were discarded, over 3 in 4", discarded, draws)));
    }
    if (filterDrew >= FEWEST && filterRejected * 4 > filterDrew * 3) {
      return Optional.of(
          new Fact(
              "filter",
              Plain.format(
                  "filters rejected %,d of the %,d values they drew in the first %,d tries, over 3 in 4",
                  filterRejected, filterDrew, draws)));
    }
    return Optional.empty();
  }

  /// The warning for a slow window, unless it's allowed: the header with the seed, the rerun line,
  /// how long drawing took, then what to do. Slow drawing is most often costly work in a `map`,
  /// `filter` or `flatMap`, which each try and each shrink candidate pays again, so that comes
  /// first; bounding the sizes second.
  Optional<String> slow(String property, long seed, Optional<String> rerun) {
    if (drawing <= SLOW_NANOS || allowed.containsKey("slow")) {
      return Optional.empty();
    }
    var header = Plain.format("proptastic: %s drew slowly (seed %s)", property, Settings.hex(seed));
    var facts = new ArrayList<Fact>();
    rerun.ifPresent(line -> facts.add(new Fact(Report.RERUN, line)));
    var hints =
        List.of(
            Plain.format(
                "slow: drawing the first %,d tries' values took %.1f s, not counting the checks",
                draws, drawing / 1e9),
            "look for costly work in map, filter or flatMap: do it once, outside the domain, or in"
                + " the check",
            "or " + BOUND,
            "or say why it's fine: .allow(\"slow\", \"…\")");
    return Optional.of(Report.block(header, facts, hints, Report.width()));
  }

  /// The failure: a fact for each check failed, the rerun line, then what to do.
  static String failure(String header, List<Fact> failed, Optional<String> rerun) {
    var facts = new ArrayList<>(failed);
    rerun.ifPresent(line -> facts.add(new Fact(Report.RERUN, line)));
    var hints = new ArrayList<String>();
    for (var fact : failed) {
      hints.add(
          fact.key().equals("filter")
              ? "build values that meet the filter, in place of discarding the rest"
              : BOUND);
    }
    hints.add("or say why it's fine: .allow(\"" + failed.get(0).key() + "\", \"…\")");
    return Report.block(header, facts, hints, Report.width());
  }
}
