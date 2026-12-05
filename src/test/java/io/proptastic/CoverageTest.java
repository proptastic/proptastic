package io.proptastic;

import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.Coverage.Standing;
import java.util.Map;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

/**
 * The sequential test {@code require} is judged by (decision 107): its bound is a true bound, a
 * share at or above the threshold is almost never called too rare, a clear shortfall always is, and
 * a share near the threshold ends incomplete rather than passing.
 */
class CoverageTest {
  /** How many runs each simulation makes, a seed each. */
  private static final int RUNS = 2_000;

  /** The tries a property asks for unless it says. */
  private static final int TRIES = 100;

  @Test
  void theThresholdIsNineTenthsOfTheShareAsked() {
    assertThat(Coverage.TOLERANCE).isEqualTo(0.9);
    assertThat(Coverage.MORE).isEqualTo(64);
    assertThat(Coverage.LOOKS).isEqualTo(7);
  }

  /** Chernoff–Hoeffding's bound is never below the binomial tail it bounds. */
  @Test
  void theChanceIsNeverBelowTheExactTail() {
    double threshold = 0.09;
    for (int tries : new int[] {10, 100, 1_000, 6_400}) {
      for (int held = 0; held <= tries; held += Math.max(1, tries / 50)) {
        double bound = Coverage.chance(held, tries, threshold);
        double tail =
            held < threshold * tries
                ? lowerTail(held, tries, threshold)
                : upperTail(held, tries, threshold);
        assertThat(bound).as("%d of %d", held, tries).isGreaterThanOrEqualTo(tail * (1 - 1e-9));
      }
    }
  }

  @Test
  void noneHeldInAHundredIsTheChanceNoneWould() {
    // at k = 0 the bound is exact: 0.91^100
    assertThat(Coverage.chance(0, 100, 0.09)).isCloseTo(Math.pow(0.91, 100), within(1e-15));
    assertThat(Coverage.chance(9, 100, 0.09)).isEqualTo(1.0);
  }

  @Test
  void aShareFarAboveIsEnoughAtOnce() {
    assertThat(Coverage.standing(50, 100, 0.10, 1e-9)).isEqualTo(Standing.ENOUGH);
  }

  @Test
  void noneHeldInAHundredIsTooRareOnlyAtALooserCertainty() {
    assertThat(Coverage.standing(0, 100, 0.10, 1e-9)).isEqualTo(Standing.UNSURE);
    assertThat(Coverage.standing(0, 100, 0.10, 1e-3)).isEqualTo(Standing.TOO_RARE);
    assertThat(Coverage.standing(0, 400, 0.10, 1e-9)).isEqualTo(Standing.TOO_RARE);
  }

  /**
   * The worst case for a false alarm is a share right at the threshold: over 2,000 runs at the
   * default certainty, none is called too rare.
   */
  @Test
  void aShareAtTheThresholdIsNeverCalledTooRare() {
    var outcomes = simulate(0.09, 0.10, 1e-9);
    assertThat(outcomes.tooRare).isZero();
  }

  /**
   * At a certainty loose enough to see, the false alarms stay under it: a share at the threshold
   * called too rare in at most 5% of runs at {@code PROPTASTIC_CERTAINTY=0.05}.
   */
  @Test
  void falseAlarmsStayUnderTheCertaintyAsked() {
    var outcomes = simulate(0.09, 0.10, 0.05);
    assertThat(outcomes.tooRare).isLessThanOrEqualTo(RUNS / 20);
  }

  /** And a share below the threshold is called enough no more often than the certainty says. */
  @Test
  void falsePassesStayUnderTheCertaintyAsked() {
    var outcomes = simulate(0.089, 0.10, 0.05);
    assertThat(outcomes.enough).isLessThanOrEqualTo(RUNS / 20);
    assertThat(simulate(0.089, 0.10, 1e-9).enough).isZero();
  }

  /** A share half the one asked for fails in every run, before the cap. */
  @Test
  void aClearShortfallAlwaysFails() {
    var outcomes = simulate(0.05, 0.10, 1e-9);
    assertThat(outcomes.tooRare).isEqualTo(RUNS);
  }

  /** A share twice the one asked for is enough in every run. */
  @Test
  void aShareClearlyMetAlwaysPasses() {
    var outcomes = simulate(0.20, 0.10, 1e-9);
    assertThat(outcomes.enough).isEqualTo(RUNS);
  }

  /** A share right at the threshold is never silently passed: it ends incomplete. */
  @Test
  void aShareAtTheThresholdEndsIncomplete() {
    var outcomes = simulate(0.09, 0.10, 1e-9);
    assertThat(outcomes.incomplete).isEqualTo(RUNS);
  }

  /** How many runs ended each way. */
  private static final class Outcomes {
    int enough;
    int tooRare;
    int incomplete;
  }

  /**
   * {@value #RUNS} runs of a label held with chance {@code share}, {@code asked} for, judged as a
   * run judges: after {@value #TRIES} tries, then each doubling up to {@link Coverage#MORE} times.
   */
  private static Outcomes simulate(double share, double asked, double certainty) {
    var outcomes = new Outcomes();
    for (int seed = 0; seed < RUNS; seed++) {
      var random = new SplittableRandom(seed);
      var judge = new Coverage.Judge(Map.of("label", asked * 100), certainty, false);
      int held = 0;
      int tried = 0;
      for (int limit = TRIES; ; limit *= 2) {
        for (; tried < limit; tried++) {
          held += random.nextDouble() < share ? 1 : 0;
        }
        var verdict = judge.look(Map.of("label", held), tried);
        if (!verdict.tooRare().isEmpty()) {
          outcomes.tooRare++;
          break;
        }
        if (verdict.unsure().isEmpty()) {
          outcomes.enough++;
          break;
        }
        if (limit == TRIES * Coverage.MORE) {
          outcomes.incomplete++;
          break;
        }
      }
    }
    return outcomes;
  }

  /** The chance of {@code held} or fewer in {@code tries} at {@code share}, summed exactly. */
  private static double lowerTail(int held, int tries, double share) {
    double sum = 0;
    for (int count = 0; count <= held; count++) {
      sum += Math.exp(logBinomial(count, tries, share));
    }
    return sum;
  }

  /** The chance of {@code held} or more in {@code tries} at {@code share}, summed exactly. */
  private static double upperTail(int held, int tries, double share) {
    double sum = 0;
    for (int count = held; count <= tries; count++) {
      sum += Math.exp(logBinomial(count, tries, share));
    }
    return sum;
  }

  private static double logBinomial(int count, int tries, double share) {
    return logFactorial(tries)
        - logFactorial(count)
        - logFactorial(tries - count)
        + count * Math.log(share)
        + (tries - count) * Math.log1p(-share);
  }

  /** {@code ln(n!)} for each {@code n} up to the most tries a run makes. */
  private static final double[] LOG_FACTORIALS = logFactorials(TRIES * 64);

  private static double[] logFactorials(int most) {
    var table = new double[most + 1];
    for (int number = 2; number <= most; number++) {
      table[number] = table[number - 1] + Math.log(number);
    }
    return table;
  }

  private static double logFactorial(int number) {
    return LOG_FACTORIALS[number];
  }

  private static org.assertj.core.data.Offset<Double> within(double offset) {
    return org.assertj.core.data.Offset.offset(offset);
  }
}
