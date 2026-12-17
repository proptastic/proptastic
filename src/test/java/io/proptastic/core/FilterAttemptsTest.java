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
    return drawn(keep, false, values);
  }

  /**
   * The choices {@code values} draw, each filter attempt kept where {@code keep} says, and one that
   * draws an odd number drawing a 0 or 1 more where {@code oddDrawsMore}.
   */
  private static TypedChoices drawn(LongPredicate keep, boolean oddDrawsMore, long... values) {
    var choices = Choices.spanned(TypedChoices.untyped(values));
    choices.choice(1);
    int filter = choices.open(Spans.Label.FILTER);
    for (int each = 0; each < 100; each++) {
      int attempt = choices.open(Spans.Label.ATTEMPT);
      choices.choice(1);
      long number = choices.choice(1_000);
      if (oddDrawsMore && number % 2 == 1) {
        choices.choice(1);
      }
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

  /** A best of 500 drawn by a filter that keeps tens, its attempt's first choice 1, 7 after it. */
  private static final TypedChoices BEST = drawn(FilterAttemptsTest::tens, 1, 1, 500, 7);

  @Test
  void theAttemptIsDrawnAgainAfterItOneHigherEachTimeUpTo99Times() {
    var ahead = Objects.requireNonNull(FilterAttempts.ahead(BEST, 2, 100));
    var values =
        LongStream.concat(
                LongStream.of(1),
                LongStream.rangeClosed(100, 199).flatMap(number -> LongStream.of(1, number)))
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
    assertArrayEquals(new long[] {1, 1, 495, 1, 496, 1, 497, 1, 498, 1, 499, 7}, ahead.values());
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
  void theFilterKeepsOneOfFewAhead() {
    var ahead = Objects.requireNonNull(FilterAttempts.ahead(BEST, 2, 495));
    assertEquals(3, ahead.kept(drawn(number -> number == 498, ahead.values())));
  }

  /**
   * An attempt that draws more than the lowered one did puts the attempts after it out of step with
   * those ahead, so a value the filter kept there isn't one of theirs.
   */
  @Test
  void aValueKeptOutOfStepWithTheAttemptsAheadIsNoneOfThem() {
    var ahead = Objects.requireNonNull(FilterAttempts.ahead(BEST, 2, 101));
    assertEquals(-1, ahead.kept(drawn(number -> number == 1, true, ahead.values())));
  }

  /** An attempt with nothing drawn after it is the one kept, whatever spans come before it. */
  @Test
  void anAttemptWithNoneAfterItIsTheOneKept() {
    var alone = Choices.spanned(TypedChoices.untyped(5));
    int attempt = alone.open(Spans.Label.ATTEMPT);
    alone.choice(1_000);
    alone.close(attempt);
    var ahead = new FilterAttempts.Ahead(new long[] {5, 6}, new long[] {1_000, 1_000}, 0, 0, 1, 1);
    assertEquals(0, ahead.kept(alone.drawn()));
  }

  /** Only a later attempt of the same filter is one it kept: another span in it isn't. */
  @Test
  void aSpanAfterTheAttemptThatIsNoAttemptIsNotKept() {
    var choices = Choices.spanned(TypedChoices.untyped(5, 6));
    int filter = choices.open(Spans.Label.FILTER);
    int attempt = choices.open(Spans.Label.ATTEMPT);
    choices.choice(1_000);
    choices.close(attempt);
    int other = choices.open(Spans.Label.DRAW);
    choices.choice(1_000);
    choices.close(other);
    choices.close(filter);
    var ahead = new FilterAttempts.Ahead(new long[] {5, 6}, new long[] {1_000, 1_000}, 0, 0, 1, 1);
    assertEquals(0, ahead.kept(choices.drawn()));
  }

  @Test
  void choicesWithNoSpansSayNothingWasKept() {
    var ahead = Objects.requireNonNull(FilterAttempts.ahead(BEST, 2, 495));
    assertEquals(-1, ahead.kept(TypedChoices.of(ahead.values(), ahead.bounds())));
  }
}
