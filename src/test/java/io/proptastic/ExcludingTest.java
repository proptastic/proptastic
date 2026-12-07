package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * {@code .excluding(…)} on any domain (decision 92): whole numbers, {@code elements(…)} and dates
 * step over the values by index; any other domain rejects them as a filter does.
 */
class ExcludingTest {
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
                    .check(
                        value -> {
                          if (fails.test(value)) {
                            throw new AssertionError("fails on " + value);
                          }
                        }))
        .getMessage();
  }

  @Test
  void anExcludedNumberIsNeverDrawnAndAShrinkStepsOverIt() {
    assertThat(drawn(integers().excluding(0), 5_000)).doesNotContain(0).contains(1, -1);
    assertThat(failure(integers().excluding(0), number -> true)).contains("value = 1");
    assertThat(failure(integers().excluding(0, 1), number -> true)).contains("value = -1");
  }

  @Test
  void theEndsDrawnOftenCanBeExcludedToo() {
    var ends = drawn(longs().excluding(Long.MIN_VALUE, Long.MAX_VALUE, 0L), 5_000);
    assertThat(ends).doesNotContain(Long.MIN_VALUE, Long.MAX_VALUE, 0L);
    assertThat(ends).contains(Long.MAX_VALUE - 1, Long.MIN_VALUE + 1);
    var bounded = drawn(integers().atLeast(1).atMost(10_000).excluding(1, 10_000), 5_000);
    assertThat(bounded).doesNotContain(1, 10_000).contains(2, 9_999);
  }

  @Test
  void exhaustivelyRunsEachValueLeftOnce() {
    var seen = new ArrayList<Integer>();
    forAll(integers().atLeast(-3).atMost(3).excluding(0, 2, 99))
        .exhaustively()
        .allow("nondeterministic", "counts its checks")
        .check(seen::add);
    assertThat(seen).containsExactlyInAnyOrder(-3, -2, -1, 1, 3).startsWith(1);
  }

  @Test
  void excludingAgainLeavesOutBoth() {
    var number = integers().atLeast(0).atMost(4).excluding(1).excluding(3);
    assertThat(drawn(number, 500)).containsOnly(0, 2, 4);
  }

  @Test
  void elementsLeaveOutTheValuesGiven() {
    var sides = elements("buy", "sell", "hold", "buy").excluding("buy");
    assertThat(drawn(sides, 500)).containsOnly("sell", "hold");
    assertThat(failure(sides, side -> true)).contains("value = \"sell\"");
  }

  @Test
  void aDateIsLeftOutByIndex() {
    var day = LocalDate.of(2001, 1, 1);
    var days = dates().atLeast(day).atMost(day.plusDays(2)).excluding(day);
    assertThat(drawn(days, 500)).containsOnly(day.plusDays(1), day.plusDays(2));
  }

  @Test
  void anyOtherDomainRejectsAsAFilterDoes() {
    assertThat(drawn(strings().excluding(""), 2_000)).doesNotContain("");
    assertThatThrownBy(
            () ->
                forAll(
                        integers()
                            .atLeast(0)
                            .atMost(7)
                            .map(number -> number)
                            .excluding(1, 2, 3, 4, 5, 6, 7))
                    .seed(0x5eedL)
                    .check(number -> {}))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("filters rejected ");
  }

  @Test
  void excludingEveryValueIsRefused() {
    assertThatThrownBy(() -> integers().atLeast(1).atMost(2).excluding(1, 2))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("integers().atLeast(1).atMost(2).excluding(…) leaves no value");
    assertThatThrownBy(() -> elements("a").excluding("a"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("leaves no value");
    assertThatThrownBy(() -> longs().atLeast(5).atMost(5).excluding(5L))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
