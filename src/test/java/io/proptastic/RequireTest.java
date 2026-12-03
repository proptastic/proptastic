package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** cover: a run fails when a label is surely rarer than asked, and only then (decision 45). */
class RequireTest {
  @Test
  void aShareAtLeastTheOneAskedForPasses() {
    var tries = new AtomicInteger();
    forAll(integers().atLeast(1).atMost(4))
        .seed(0x5eedL)
        .check(
            number -> {
              tries.incrementAndGet();
              require(10, number == 2, "two");
            });
    assertThat(tries).hasValue(100);
  }

  @Test
  void aShareSurelyBelowTheOneAskedForFails() {
    var failure =
        assertThrows(
            AssertionError.class,
            () ->
                forAll(integers().atLeast(1).atMost(1_000))
                    .seed(0x5eedL)
                    .check(number -> require(10, number == 500, "five hundred")));
    assertThat(failure.getMessage())
        .contains("covered too little in ")
        .contains("too rare: \"five hundred\" in ")
        .contains(", needs 10%")
        .contains("five hundred");
  }

  /**
   * A share too rare says how to draw it more often, or to check one input of it every run as an
   * example; never with a seed, which stops drawing the case once any domain changes.
   */
  @Test
  void aShareTooRareSaysHowToDrawItOrKeepAnExample() {
    var failure =
        assertThrows(
            AssertionError.class,
            () ->
                forAll(integers().atLeast(1).atMost(1_000))
                    .seed(0x5eedL)
                    .check(number -> require(10, number == 500, "five hundred")));
    assertThat(failure.getMessage())
        .contains(
            "\n  ! draw it more often: weighted(…), .edges(…), averageSize(…) or a domain of its"
                + " own\n    or check one input you know every run: .example(…), in place of"
                + " require\n")
        .doesNotContain(".seed(");
  }

  /**
   * One try in 11 is about 9.1%: below 10% at 100 tries, but not surely, so the run draws more, up
   * to 16 times as many, and still not surely below there, passes.
   */
  @Test
  void aShareJustBelowButNotSurelySoDrawsMoreTriesThenPasses() {
    var tries = new AtomicInteger();
    forAll(booleans())
        .seed(0x5eedL)
        .check(flag -> require(10, tries.incrementAndGet() % 11 == 0, "one in eleven"));
    assertThat(tries).hasValue(1_600);
  }

  @Test
  void theBoundIsWilsonsAtAboutOneInTwoThousand() {
    assertThat(Coverage.upper(0, 100)).isBetween(0.09, 0.1);
    assertThat(Coverage.upper(0, 1_600)).isLessThan(0.01);
    assertThat(Coverage.upper(50, 100)).isBetween(0.65, 0.67);
  }

  @Test
  void oneLabelAsksForOneShare() {
    assertThatThrownBy(
            () ->
                forAll(booleans())
                    .check(
                        flag -> {
                          require(10, flag, "set");
                          require(20, flag, "set");
                        }))
        .hasRootCauseInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void aShareIsAbove0AndAtMost100() {
    assertThatThrownBy(() -> require(0, true, "none")).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> require(101, true, "all"))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
