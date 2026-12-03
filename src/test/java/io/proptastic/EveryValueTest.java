package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.PropertyFailure;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** .everyValue(): every value the draws can take, once each, simplest first (decision 47). */
class EveryValueTest {
  enum Side {
    BUY,
    SELL
  }

  record Order(Side side, boolean urgent) {}

  @Test
  void everyPairRunsOnceSimplestFirst() {
    var seen = new ArrayList<String>();
    forAll(booleans(), elements("a", "b", "c"))
        .everyValue()
        .check((flag, letter) -> seen.add(flag + letter));
    assertThat(seen).hasSize(6).doesNotHaveDuplicates().startsWith("falsea");
  }

  @Test
  void aBoundedNumberIsEachNumberInItsRange() {
    var seen = new ArrayList<Integer>();
    forAll(integers().atLeast(1).atMost(50)).everyValue().check(seen::add);
    assertThat(seen)
        .hasSize(50)
        .doesNotHaveDuplicates()
        .allMatch(number -> number >= 1 && number <= 50);
  }

  @Test
  void recordsEnumsAndOptionalsAreEveryCombination() {
    var orders = new ArrayList<Order>();
    forAll(any(Order.class)).everyValue().check(orders::add);
    assertThat(orders).hasSize(4).doesNotHaveDuplicates();
    var maybe = new ArrayList<Optional<Boolean>>();
    forAll(optionals(booleans())).everyValue().check(maybe::add);
    assertThat(maybe)
        .containsExactlyInAnyOrder(Optional.empty(), Optional.of(false), Optional.of(true));
  }

  @Test
  void theFirstFailingValueFailsAndShrinks() {
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(integers().atLeast(1).atMost(10))
                    .everyValue()
                    .check(number -> assertThat(number).isLessThan(7)));
    assertThat(failure.getMessage()).contains("number = 7\n");
  }

  @Test
  void drawsWithTooManyValuesAreRefused() {
    assertThatThrownBy(() -> forAll(lists(integers())).everyValue().check(numbers -> {}))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("more than 100,000");
  }

  @Test
  void coverIsExactOverEveryValue() {
    var failure =
        assertThrows(
            AssertionError.class,
            () ->
                forAll(integers().atLeast(1).atMost(20))
                    .everyValue()
                    .check(number -> cover(10, number == 1, "one")));
    assertThat(failure.getMessage()).contains("too rare: \"one\" in 1 of 20 tries (5%), needs 10%");
  }

  @Test
  void theSimplestComesFirst() {
    var seen = new ArrayList<List<Object>>();
    forAll(integers().atLeast(-2).atMost(2), booleans())
        .everyValue()
        .check((number, flag) -> seen.add(List.of(number, flag)));
    assertThat(seen.get(0)).isEqualTo(List.of(0, false));
    assertThat(seen).hasSize(10);
  }
}
