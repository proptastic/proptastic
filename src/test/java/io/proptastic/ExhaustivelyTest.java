package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.PropertyFailure;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** .exhaustively(): every value the draws can take, once each, simplest first (decision 47). */
class ExhaustivelyTest {
  enum Side {
    BUY,
    SELL
  }

  record Order(Side side, boolean urgent) {}

  @Test
  void everyPairRunsOnceSimplestFirst() {
    var seen = new ArrayList<String>();
    forAll(booleans(), elements("a", "b", "c"))
        .exhaustively()
        .allow("nondeterministic", "counts its checks")
        .check((flag, letter) -> seen.add(flag + letter));
    assertThat(seen).hasSize(6).doesNotHaveDuplicates().startsWith("falsea");
  }

  /** How many draws it took to count {@code domain}'s sequences, up to 100, or find too many. */
  private static int drawsToCount(Domain<?> domain, boolean fits) {
    var drew = new AtomicInteger();
    var every =
        Exhaustive.every(
            choices -> {
              drew.incrementAndGet();
              domain.drawFrom(new Source(choices));
            },
            100);
    assertThat(every.isPresent()).isEqualTo(fits);
    return drew.get();
  }

  /**
   * So a random pass, which counts its domains' ways for its hint, never counts far for nothing.
   */
  @Test
  void aDomainWithTooManyIsToldByItsFirstDraws() {
    assertThat(drawsToCount(integers().atLeast(0).atMost(99), true)).isEqualTo(100);
    assertThat(drawsToCount(integers().atLeast(0).atMost(100), false)).isEqualTo(1);
    assertThat(drawsToCount(longs(), false)).isEqualTo(1);
    // each element adds its flag's other way and its own
    assertThat(drawsToCount(lists(booleans()), false)).isLessThan(100);
  }

  @Test
  void aBoundedNumberIsEachNumberInItsRange() {
    var seen = new ArrayList<Integer>();
    forAll(integers().atLeast(1).atMost(50))
        .exhaustively()
        .allow("nondeterministic", "counts its checks")
        .check(seen::add);
    assertThat(seen)
        .hasSize(50)
        .doesNotHaveDuplicates()
        .allMatch(number -> number >= 1 && number <= 50);
  }

  @Test
  void recordsEnumsAndOptionalsAreEveryCombination() {
    var orders = new ArrayList<Order>();
    forAll(any(Order.class))
        .exhaustively()
        .allow("nondeterministic", "counts its checks")
        .check(orders::add);
    assertThat(orders).hasSize(4).doesNotHaveDuplicates();
    var maybe = new ArrayList<Optional<Boolean>>();
    forAll(optionals(booleans()))
        .exhaustively()
        .allow("nondeterministic", "counts its checks")
        .check(maybe::add);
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
                    .exhaustively()
                    .check(number -> assertThat(number).isLessThan(7)));
    assertThat(failure.getMessage()).contains("number = 7\n");
  }

  @Test
  void drawsWithTooManyValuesAreRefused() {
    assertThatThrownBy(() -> forAll(lists(integers())).exhaustively().check(numbers -> {}))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("more than 100,000");
  }

  /** 100,000 values is the most: a domain of exactly that many runs, one more is refused. */
  @Test
  void theMostIsOneHundredThousandValues() {
    var ran = new int[1];
    forAll(integers().atLeast(1).atMost(100_000))
        .exhaustively()
        .allow("nondeterministic", "counts its checks")
        .check(number -> ran[0]++);
    assertThat(ran[0]).isEqualTo(100_000);
    assertThatThrownBy(
            () -> forAll(integers().atLeast(1).atMost(100_001)).exhaustively().check(number -> {}))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("more than 100,000");
  }

  /**
   * A set a repeated element leaves the same size goes on and on, each sequence longer than the
   * last: it's refused, quickly, as any domain too large is, and a random pass of many tries makes
   * no hint, without reading the n² choices counting them would take.
   */
  @Test
  void aDomainThatGoesOnGrowingIsRefusedWithoutCountingIt() {
    assertThatThrownBy(() -> forAll(sets(integers())).exhaustively().check(set -> {}))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("more than 100,000");
    var tried = new int[1];
    forAll(sets(integers()))
        .tries(40_000)
        .seed(0x5eedL)
        .allow("nondeterministic", "counts its checks")
        .check(set -> tried[0]++);
    assertThat(tried[0]).isEqualTo(40_000);
  }

  @Test
  void coverIsExactOverEveryValue() {
    var failure =
        assertThrows(
            AssertionError.class,
            () ->
                forAll(integers().atLeast(1).atMost(20))
                    .exhaustively()
                    .check(number -> require(10, number == 1, "one")));
    assertThat(failure.getMessage()).contains("too rare: \"one\" in 1 of 20 tries (5%), needs 10%");
  }

  /** One in ten is exactly the 10% asked: each value counts once, no more and no fewer. */
  @Test
  void aShareOfExactlyWhatWasAskedPasses() {
    var seen = new ArrayList<Integer>();
    forAll(integers().atLeast(1).atMost(10))
        .exhaustively()
        .allow("nondeterministic", "counts its checks")
        .check(number -> {
          seen.add(number);
          require(10, number == 1, "one");
        });
    assertThat(seen).hasSize(10);
  }

  /** A discarded value isn't a try, yet it has run: the run ends once every value has. */
  @Test
  void valuesTheCheckDiscardsEndTheRunToo() {
    var seen = new ArrayList<Integer>();
    forAll(integers().atLeast(1).atMost(20))
        .exhaustively()
        .allow("nondeterministic", "counts its checks")
        .check(number -> {
          seen.add(number);
          assume(number != 7);
        });
    assertThat(seen).hasSize(20).doesNotHaveDuplicates();
  }

  @Test
  void theSimplestComesFirst() {
    var seen = new ArrayList<List<Object>>();
    forAll(integers().atLeast(-2).atMost(2), booleans())
        .exhaustively()
        .allow("nondeterministic", "counts its checks")
        .check((number, flag) -> seen.add(List.of(number, flag)));
    assertThat(seen.get(0)).isEqualTo(List.of(0, false));
    assertThat(seen).hasSize(10);
  }
}
