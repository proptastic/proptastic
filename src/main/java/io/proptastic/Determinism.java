package io.proptastic;

import io.proptastic.core.Plain;
import io.proptastic.core.Report;
import io.proptastic.core.Report.Fact;
import io.proptastic.core.Settings;
import io.proptastic.core.TypedChoices;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BiPredicate;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * The {@code nondeterministic} health check (decision 160): whether the same choices give the same
 * outcome. Shrinking, replay, pins and the corpus all take a property's outcome to be a function of
 * its choices; when it isn't, a counterexample doesn't come back and a shrink stops at a value that
 * passes. After the tries, up to {@value #MOST} of those that passed, spread evenly over them, run
 * again from their own choices; while shrinking, every {@value #EVERY}th candidate does, up to
 * {@value #MOST}. Another outcome, a failure where it passed, a pass where it failed, or not the
 * same failure, warns once on stderr, as {@code slow} does; the run's outcome doesn't change.
 */
final class Determinism {
  /** The check's name, as {@code .allow} takes it. */
  static final String CHECK = "nondeterministic";

  /** The most passing tries, and the most shrink candidates, run again. */
  static final int MOST = 10;

  /** Every how many shrink candidates one runs again. */
  static final int EVERY = 10;

  /** The most passing tries kept to choose from; past that, every other one goes. */
  static final int KEPT = 1_000;

  /**
   * How the run runs choices again and what it says: its property's name, whether the check is
   * allowed, a try from choices, whether two failures are the same bug, whether the budget has run
   * out, and the run's seed and rerun line.
   */
  record Again(
      String property,
      boolean allowed,
      Function<TypedChoices, Runner.Attempt> attempt,
      BiPredicate<Throwable, Throwable> same,
      boolean ranOut,
      long seed,
      Optional<String> rerun) {

    /** Whether a try may run again now: not allowed, or once the budget has run out, it can't. */
    boolean may() {
      return !allowed && !ranOut;
    }
  }

  /** Set while a try runs again, so what counts the tries, as a model's outcomes, leaves it out. */
  private static final ThreadLocal<Boolean> AGAIN = new ThreadLocal<>();

  private final List<Integer> numbers = new ArrayList<>();
  private final List<TypedChoices> passed = new ArrayList<>();
  private int stride = 1;
  private int seen;

  /** How many candidates until the next runs again. */
  private int untilAgain = EVERY;

  private int checked;
  private boolean warned;

  /** A try that passed, its number and its choices, kept if it falls on the stride. */
  void passed(int number, TypedChoices drawn) {
    if (seen++ % stride != 0) {
      return;
    }
    numbers.add(number);
    passed.add(drawn);
    if (passed.size() >= 2 * KEPT) {
      for (int index = 0; index < KEPT; index++) {
        numbers.set(index, numbers.get(2 * index));
        passed.set(index, passed.get(2 * index));
      }
      numbers.subList(KEPT, numbers.size()).clear();
      passed.subList(KEPT, passed.size()).clear();
      stride *= 2;
    }
  }

  /** Where the tries run again sit among those kept: up to {@value #MOST}, spread evenly. */
  static List<Integer> spread(int kept) {
    int count = Math.min(MOST, kept);
    var places = new ArrayList<Integer>();
    for (int index = 0; index < count; index++) {
      places.add((int) ((2L * index + 1) * kept / (2L * count)));
    }
    return places;
  }

  /** Whether the try running on this thread is one run again, which counts as no try. */
  static boolean runningAgain() {
    return AGAIN.get() != null;
  }

  /** What a try adds to a count of tries or runs: 1, or 0 for one run again. */
  static int one() {
    return runningAgain() ? 0 : 1;
  }

  /** {@code drawn} run again, marked so while it runs. */
  private static Runner.Attempt runAgain(Again again, TypedChoices drawn) {
    AGAIN.set(true);
    try {
      return again.attempt().apply(drawn);
    } finally {
      AGAIN.remove();
    }
  }

  /** The tries that passed, some run again once they all have; warns if one fails now. */
  void afterTries(Again again) {
    for (int place : spread(passed.size())) {
      if (warned || !again.may()) {
        return;
      }
      var attempt = runAgain(again, passed.get(place));
      if (attempt.failed()) {
        warn(
            again,
            Plain.format(
                "try %,d passed, then failed when run again from the same choices",
                numbers.get(place)));
      }
    }
  }

  /** A shrink candidate that ran as {@code first}: every {@value #EVERY}th runs again. */
  void candidate(TypedChoices drawn, Runner.Attempt first, Again again) {
    if (--untilAgain > 0) {
      return;
    }
    untilAgain = EVERY;
    if (checked >= MOST || warned || !again.may()) {
      return;
    }
    checked++;
    var second = runAgain(again, drawn);
    differs(first.failure(), second.failure(), again.same())
        .ifPresent(
            what ->
                warn(
                    again,
                    "a candidate while shrinking "
                        + what
                        + " when run again from the same choices"));
  }

  /** How two runs of the same choices differ, if they do: none when both passed or failed alike. */
  static Optional<String> differs(
      @Nullable Throwable first,
      @Nullable Throwable second,
      BiPredicate<Throwable, Throwable> same) {
    if (first == null) {
      return second == null ? Optional.empty() : Optional.of("passed, then failed");
    }
    if (second == null) {
      return Optional.of("failed, then passed");
    }
    return same.test(first, second)
        ? Optional.empty()
        : Optional.of("failed, then failed otherwise");
  }

  private void warn(Again again, String what) {
    warned = true;
    System.err.println(warning(again.property(), again.seed(), what, again.rerun()));
  }

  /** The warning: the header, the rerun line, what ran differently, then what to do. */
  static String warning(String property, long seed, String what, Optional<String> rerun) {
    var header =
        Plain.format(
            "proptastic: %s ran differently from the same choices (seed %s)",
            property, Settings.hex(seed));
    var facts = new ArrayList<Fact>();
    rerun.ifPresent(line -> facts.add(new Fact(Report.RERUN, line)));
    var hints =
        List.of(
            CHECK + ": " + what,
            "look for the clock, hash codes, threads of its own, or state an earlier try left",
            "or say why it's fine: .allow(\"" + CHECK + "\", \"…\")");
    return Report.block(header, facts, hints, Report.width());
  }
}
