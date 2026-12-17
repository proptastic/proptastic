package io.proptastic.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Objects;
import java.util.function.LongPredicate;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;

/**
 * The attempts ahead of a lowered choice a filter drew, and what a run of them says (decision 183).
 * Each draw here is a filter as a domain draws one: a flag, then the filter's attempts, each a 0 or
 * 1 and a number up to 1,000 in its span, then a number after it.
 */
class FilterAttemptsTest {
  /** The choices {@code values} draw, each filter attempt kept where {@code keep} says. */
  private static TypedChoices drawn(LongPredicate keep, long... values) {
    var choices = Choices.spanned(TypedChoices.untyped(values));
    choices.choice(1);
    int filter = choices.open(Spans.Label.FILTER);
    for (int each = 0; each < 100; each++) {
      int attempt = choices.open(Spans.Label.ATTEMPT);
      choices.choice(1);
      long number = choices.choice(1_000);
      choices.close(attempt);
      if (keep.test(number)) {
        break;
      }
    }
    choices.close(filter);
    choices.choice(1_000);
    return choices.drawn();
  }

  private static boolean tens(long number) {
    return number % 10 == 0;
  }

  /** A best of 500 drawn by a filter that keeps tens, 7 after it. */
  private static final TypedChoices BEST = drawn(FilterAttemptsTest::tens, 1, 0, 500, 7);

  @Test
  void theAttemptIsDrawnAgainAfterItOneHigherEachTimeUpTo99Times() {
    var ahead = Objects.requireNonNull(FilterAttempts.ahead(BEST, 2, 100));
    var values =
        LongStream.concat(
                LongStream.of(1),
                LongStream.rangeClosed(100, 199).flatMap(number -> LongStream.of(0, number)))
            .toArray();
    var expected = LongStream.concat(LongStream.of(values), LongStream.of(7)).toArray();
    assertArrayEquals(expected, ahead.values());
    assertEquals(1, ahead.bounds()[0]);
    assertEquals(1, ahead.bounds()[199]);
    assertEquals(1_000, ahead.bounds()[200]);
    assertEquals(1_000, ahead.bounds()[ahead.bounds().length - 1]);
    assertEquals(2, ahead.at());
    assertEquals(1, ahead.from());
    assertEquals(3, ahead.end());
    assertEquals(99, ahead.copies());
    assertEquals(100, ahead.lowered());
  }

  @Test
  void theAttemptsAheadStopBelowTheBestsValue() {
    var ahead = Objects.requireNonNull(FilterAttempts.ahead(BEST, 2, 495));
    assertEquals(4, ahead.copies());
    assertArrayEquals(new long[] {1, 0, 495, 0, 496, 0, 497, 0, 498, 0, 499, 7}, ahead.values());
  }

  @Test
  void noneAheadWhereNoValueFitsBelowTheBestsOrNoFilterDrewTheChoice() {
    assertNull(FilterAttempts.ahead(BEST, 2, 499));
    assertNull(FilterAttempts.ahead(BEST, 2, 500));
    assertNull(FilterAttempts.ahead(BEST, 0, 0));
    assertNull(FilterAttempts.ahead(BEST, 4, 3));
  }

  @Test
  void theFilterKeepsTheLeastValueAheadItKeeps() {
    var ahead = Objects.requireNonNull(FilterAttempts.ahead(BEST, 2, 101));
    var ran = drawn(FilterAttemptsTest::tens, ahead.values());
    assertEquals(9, ahead.kept(ran));
    // the number after the filter read the 10th ahead
    assertTrue(ahead.readPast(ran, 9));
    assertFalse(ahead.readPast(ran, 10));
  }

  @Test
  void theFilterKeepsTheLoweredValueItself() {
    var ahead = Objects.requireNonNull(FilterAttempts.ahead(BEST, 2, 100));
    var ran = drawn(FilterAttemptsTest::tens, ahead.values());
    assertEquals(0, ahead.kept(ran));
    assertTrue(ahead.readPast(ran, 0));
  }

  @Test
  void aFilterThatKeepsNoneAheadReadsWhatComesAfterThem() {
    var ahead = Objects.requireNonNull(FilterAttempts.ahead(BEST, 2, 495));
    var ran = drawn(number -> number == 0, ahead.values());
    assertEquals(-1, ahead.kept(ran));
  }

  @Test
  void choicesWithNoSpansSayNothingWasKept() {
    var ahead = Objects.requireNonNull(FilterAttempts.ahead(BEST, 2, 495));
    assertEquals(-1, ahead.kept(TypedChoices.of(ahead.values(), ahead.bounds())));
  }
}
