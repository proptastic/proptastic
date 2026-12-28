package io.proptastic;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.atLeast;
import static io.proptastic.bounds.Bounds.atMost;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.proptastic.core.Report.Fact;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The health checks over a run's first 100 random draws (decision 46). */
class HealthTest {
  @Test
  void mostTriesDiscardedFailTheFilterCheck() {
    // n % 100 == 0 discards nearly 9 in 10 of integers(), well past the 3 in 4 the check allows,
    // so seeds 1 to 50 all show it; n % 8 discarded about 77%, a coin toss for each seed, and n %
    // 64 less once integers() drew the widths, half of them multiples of 64 (decision 149)
    assertThatThrownBy(
            () -> forAll(integers()).seed(0x5eedL).check(number -> assume(number % 100 == 0)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("failed a health check")
        .hasMessageContaining("tries were discarded, over 3 in 4");
  }

  @Test
  void aFilterRejectingMostValuesFailsTheFilterCheck() {
    assertThatThrownBy(() ->
            forAll(integers().atLeast(1).atMost(1_000).filter(number -> number % 10 == 0))
                .seed(0x5eedL)
                .check(number -> {}))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("filters rejected ");
  }

  /** Fewer draws than the window are judged once the tries end, but never under 20. */
  @Test
  void aShortRunIsJudgedOnTheDrawsItMade() {
    assertThatThrownBy(() -> mostlyRejected(20))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("values they drew in the first 20 tries, over 3 in 4");
    mostlyRejected(19);
  }

  /** Judged when the window fills, a run isn't judged again as it ends: it would warn twice. */
  @Test
  void aRunIsJudgedOnce() {
    var health = new Health(Map.of());
    for (int draw = 0; draw < Health.WINDOW; draw++) {
      health.count(1, false, new long[3]);
    }
    assertThat(health.waiting()).isTrue();
    assertThat(health.judge()).isEmpty();
    assertThat(health.waiting()).isFalse();
    assertThat(health.full()).isFalse();
  }

  private static void mostlyRejected(int tries) {
    forAll(integers().atLeast(1).atMost(1_000).filter(number -> number % 10 == 0))
        .seed(0x5eedL)
        .tries(tries)
        .check(number -> {});
  }

  @Test
  void drawsOfTooManyChoicesFailTheLargeCheck() {
    assertThatThrownBy(() ->
            forAll(lists(strings().ofLength(atLeast(60), atMost(70))).ofSize(atLeast(200)))
                .seed(0x5eedL)
                .check(texts -> {}))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("took over 10,000 choices each, over 1 in 4");
  }

  @Test
  void aToleratedCheckIsntMade() {
    forAll(integers().atLeast(1).atMost(1_000).filter(number -> number % 10 == 0))
        .seed(0x5eedL)
        .allow("filter", "the test says so")
        .check(number -> assertThat(number % 10).isZero());
  }

  /** Every draw is large, so only the reason given keeps the check from failing. */
  @Test
  void aToleratedLargeCheckIsntMade() {
    assertThat(manyLargeDraws(Map.of()))
        .containsExactly(
            new Fact(
                "large", "100 of the first 100 draws took over 10,000 choices each, over 1 in 4"));
    assertThat(manyLargeDraws(Map.of("large", "it's a big model"))).isEmpty();
  }

  private static List<Fact> manyLargeDraws(Map<String, String> allowed) {
    var health = new Health(allowed);
    for (int draw = 0; draw < Health.WINDOW; draw++) {
      health.count(Health.LARGE + 1, false, new long[3]);
    }
    return health.judge();
  }

  @Test
  void aHealthyRunPasses() {
    forAll(integers().filter(number -> number % 2 == 0)).seed(0x5eedL).check(number -> {});
  }

  @Test
  void slowDrawingOnlyWarns() {
    var health = new Health(Map.of());
    for (int draw = 0; draw < Health.WINDOW; draw++) {
      health.count(10, false, new long[] {20_000_000L, 0, 0});
    }
    assertThat(health.judge()).isEmpty();
    assertThat(health.slow("drawsSlowly", 0x5eedL, Optional.of("PROPTASTIC_SEED=0x5eed gradle")))
        .contains(
            """
            proptastic: drawsSlowly drew slowly (seed 0x5eed)
              rerun: PROPTASTIC_SEED=0x5eed gradle
              ! slow: drawing the first 100 tries' values took 2.0 s, not counting the checks
              ! look for costly work in map, filter or flatMap: do it once, outside the domain, \
            or in the check
              ! or bound the sizes: .ofSize(atMost(…)), .ofLength(atMost(…)) or averageSize(…)
              ! or say why it's fine: .allow("slow", "…")\
            """);
    var allowed = new Health(Map.of("slow", "it's a big model"));
    allowed.count(10, false, new long[] {2_000_000_000L, 0, 0});
    assertThat(allowed.slow("drawsSlowly", 0x5eedL, Optional.empty())).isEmpty();
  }

  @Test
  void aSecondOfDrawingIsntSlow() {
    var health = new Health(Map.of());
    for (int draw = 0; draw < Health.WINDOW; draw++) {
      health.count(10, false, new long[] {10_000_000L, 0, 0});
    }
    assertThat(health.slow("drawsInASecond", 0x5eedL, Optional.empty())).isEmpty();
  }

  @Test
  void aSlowWarningWithNoRerunLineHasNone() {
    var health = new Health(Map.of());
    health.count(10, false, new long[] {1_500_000_000L, 0, 0});
    assertThat(health.slow("drawsOnce", 0x2aL, Optional.empty()))
        .get()
        .asString()
        .startsWith(
            "proptastic: drawsOnce drew slowly (seed 0x2a)\n  ! slow: drawing the first 1 ");
  }

  @Test
  void onlyTheChecksCanBeTolerated() {
    assertThatThrownBy(() -> forAll(integers()).allow("fast", "why"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("[filter, large, slow, nondeterministic]");
  }
}
