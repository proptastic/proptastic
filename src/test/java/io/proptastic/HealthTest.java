package io.proptastic;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.atLeast;
import static io.proptastic.bounds.Bounds.atMost;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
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
    assertThatThrownBy(
            () ->
                forAll(integers().atLeast(1).atMost(1_000).filter(number -> number % 10 == 0))
                    .seed(0x5eedL)
                    .check(number -> {}))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("filters rejected ");
  }

  @Test
  void drawsOfTooManyChoicesFailTheLargeCheck() {
    assertThatThrownBy(
            () ->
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
    assertThat(health.slow("drawsSlowly")).get().asString().contains("drew slowly");
    var allowed = new Health(Map.of("slow", "it's a big model"));
    allowed.count(10, false, new long[] {2_000_000_000L, 0, 0});
    assertThat(allowed.slow("drawsSlowly")).isEmpty();
  }

  @Test
  void onlyTheChecksCanBeTolerated() {
    assertThatThrownBy(() -> forAll(integers()).allow("fast", "why"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("[filter, large, slow, nondeterministic]");
  }
}
