package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** decimals().places(n) and uuids() (decision 82). */
class DecimalsAndUuidsTest {
  @BeforeEach
  void freshly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.CORPUS, "off");
  }

  @AfterEach
  void asBefore() {
    System.clearProperty(Settings.REPLAY);
    System.clearProperty(Settings.CORPUS);
  }

  private static <T> List<T> drawn(Domain<T> domain, int tries) {
    var drawn = new ArrayList<T>();
    forAll(domain).tries(tries).seed(0x5eedL).check(drawn::add);
    return drawn;
  }

  private static <T> String failure(Domain<T> domain, Predicate<T> fails) {
    return assertThrows(
            PropertyFailure.class,
            () ->
                forAll(domain)
                    .tries(2_000)
                    .seed(0x5eedL)
                    .check(value -> {
                      if (fails.test(value)) {
                        throw new AssertionError("fails on " + value);
                      }
                    }))
        .getMessage();
  }

  @Test
  void placesBoundsTheScaleAndBoundsHold() {
    var cents = decimals().atLeast(BigDecimal.ZERO).atMost(new BigDecimal("1000")).places(2);
    var amounts = drawn(cents, 3_000);
    // at most 2 places, or the value's digits at a scale of -2, an edge (decision 158)
    assertThat(amounts)
        .allMatch(amount -> (amount.scale() >= 0 && amount.scale() <= 2) || amount.scale() == -2);
    assertThat(amounts).anyMatch(amount -> amount.scale() == -2);
    assertThat(amounts)
        .allMatch(amount -> amount.signum() >= 0 && amount.compareTo(new BigDecimal("1000")) <= 0);
    assertThat(amounts).anyMatch(amount -> amount.scale() == 0);
    assertThat(amounts).anyMatch(amount -> amount.scale() == 2);
  }

  @Test
  void aFailureShrinksToFewerPlacesThenTowardZero() {
    assertThat(failure(decimals(), amount -> true))
        .contains("value = 0\n", ".example(new BigDecimal(\"0\"))");
    assertThat(failure(decimals().places(4), amount -> amount.scale() > 2))
        .contains("value = 0.000\n"); // zero at the fewest places that fail
    assertThat(failure(decimals(), amount -> amount.compareTo(new BigDecimal("2.5")) > 0))
        .contains("value = 3\n");
  }

  @Test
  void edgesIncludeTiesAndOneValueAtTwoScales() {
    var amounts = drawn(decimals().places(2), 5_000);
    assertThat(amounts).anyMatch(amount -> amount.signum() == 0 && amount.scale() == 2);
    assertThat(amounts)
        .anyMatch(amount ->
            amount.scale() > 0
                && amount.unscaledValue().mod(java.math.BigInteger.TEN).intValue() == 5);
    assertThat(amounts)
        .anyMatch(amount ->
            amount.scale() > 0
                && amount.unscaledValue().mod(java.math.BigInteger.TEN).signum() == 0);
  }

  @Test
  void exclusiveBoundsLeaveTheirValueOut() {
    var between = decimals().greaterThan(BigDecimal.ZERO).lessThan(BigDecimal.ONE).places(1);
    assertThat(drawn(between, 1_000))
        .allMatch(amount -> amount.signum() > 0 && amount.compareTo(BigDecimal.ONE) < 0);
    assertThat(failure(between, amount -> true)).contains("value = 0.1\n");
  }

  @Test
  void boundsPast64BitsAreRefusedNamingTheLimit() {
    assertThatThrownBy(() -> decimals().atMost(new BigDecimal("1e30")))
        .hasMessageContaining("past 64 bits");
    assertThatThrownBy(() -> decimals().places(-1)).hasMessageContaining("fewer than 0 places");
    assertThatThrownBy(() ->
            decimals().atLeast(new BigDecimal("0.001")).atMost(new BigDecimal("0.002")).places(2))
        .hasMessageContaining("has no values");
  }

  @Test
  void uuidsAreVersion4Or7WithTheirVariant() {
    var ids = drawn(uuids(), 3_000);
    var plain =
        ids.stream()
            .filter(id -> id.getMostSignificantBits() != 0 && id.getMostSignificantBits() != -1)
            .toList();
    assertThat(plain).allMatch(id -> (id.version() == 4 || id.version() == 7) && id.variant() == 2);
    assertThat(plain).anyMatch(id -> id.version() == 7);
    assertThat(ids).contains(new UUID(0, 0), new UUID(-1L, -1L));
    assertThat(failure(uuids(), id -> true))
        .contains(
            "value = 00000000-0000-4000-8000-000000000000",
            ".example(UUID.fromString(\"00000000-0000-4000-8000-000000000000\"))");
  }

  /** Whatever the seed: about one in five once shrank to the nil UUID, an edge of fewer choices. */
  @Test
  void aFailureShrinksToTheAnchorNotTheNilUuid() {
    for (long each = 1; each <= 100; each++) {
      long seed = each;
      var shrunk =
          assertThrows(
                  PropertyFailure.class,
                  () ->
                      forAll(uuids())
                          .seed(seed)
                          .check(id -> {
                            throw new AssertionError("no");
                          }))
              .getMessage();
      assertThat(shrunk).as("seed %d", seed).contains("id = 00000000-0000-4000-8000-000000000000");
    }
  }

  @Test
  void aBoundsOwnValueHoldsOnlyWhereTheBoundIsInclusive() {
    var one = BigDecimal.ONE;
    assertThat(decimals().atLeast(one).holds(one)).isTrue();
    assertThat(decimals().atMost(one).holds(one)).isTrue();
    assertThat(decimals().greaterThan(one).holds(one)).isFalse();
    assertThat(decimals().lessThan(one).holds(one)).isFalse();
    assertThat(decimals().atLeast(one).holds(new BigDecimal("0.9"))).isFalse();
    assertThat(decimals().atMost(one).holds(new BigDecimal("1.1"))).isFalse();
  }

  @Test
  void aValueInsideAnExclusiveBoundHolds() {
    var one = BigDecimal.ONE;
    assertThat(decimals().greaterThan(one).holds(new BigDecimal("1.1"))).isTrue();
    assertThat(decimals().lessThan(one).holds(new BigDecimal("0.9"))).isTrue();
  }
}
