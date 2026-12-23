package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.util.List;
import org.junit.jupiter.api.Test;

/** After shrinking, a failure names the draws that fail whatever their value (decision 60). */
class ExplainTest {
  private static String failure(Runnable property) {
    return assertThrows(PropertyFailure.class, property::run).getMessage();
  }

  @Test
  void aDrawThatPlaysNoPartIsNamed() {
    var said =
        failure(() ->
            forAll(integers().atLeast(0).atMost(1_000), strings())
                .seed(0x5eedL)
                .check((cents, note) -> assertTrue(cents < 100)));
    assertThat(said).contains("fails for any: note\n").contains("cents = 100");
  }

  @Test
  void drawsThatEachMatterAreNotNamed() {
    var said =
        failure(() ->
            forAll(integers().atLeast(0).atMost(9), integers().atLeast(0).atMost(9))
                .seed(0x5eedL)
                .check((first, second) -> assertTrue(!first.equals(second))));
    assertThat(said).doesNotContain("fails for any");
  }

  /**
   * A divisor of 0 fails another way, so the divisor drawn afresh doesn't always fail as the shrunk
   * input did: it mattered. Any number of cents fails the same way.
   */
  @Test
  void anotherKindOfFailureMeansTheDrawMattered() {
    var said =
        failure(() ->
            forAll(integers().atLeast(0).atMost(1_000), integers().atLeast(0).atMost(9))
                .seed(0x5eedL)
                .check((cents, divisor) -> {
                  if (divisor == 0) {
                    throw new IllegalStateException("no divisor");
                  }
                  assertTrue(cents < 0);
                }));
    assertThat(said).contains("fails for any: cents\n");
  }

  /**
   * Five waits that must add up to less than 9 ms shrink to {@code [0, 0, 0, 0, 9]}, and hardly a
   * fresh five adds up to less, so fresh draws alone said the waits didn't matter. Their simplest
   * value, five 0s, passes, and is tried first (decision 197): they mattered, and their parts are
   * checked instead, the last wait the one that does.
   */
  @Test
  void aDrawThatFailsFromAThresholdUpMattered() {
    var said =
        failure(() ->
            forAll(lists(integers().atLeast(0).atMost(100)).ofSize(5), integers())
                .seed(0x5eedL)
                .check((waits, retries) -> assertTrue(total(waits) < 9)));
    assertThat(said).contains("waits = [_, _, _, _, 9]").contains("fails for any: retries\n");
  }

  /**
   * The simplest value's try comes before the fresh ones, not in place of one: with one fresh try,
   * a draw that fails at its simplest value and passes at its fresh one mattered.
   */
  @Test
  void theSimplestValueIsATryMore() {
    var property = Settings.REDRAWS;
    try {
      System.setProperty(property, "1");
      var said =
          failure(() ->
              forAll(integers().atLeast(0).atMost(1_000), integers().atLeast(0).atMost(1_000))
                  .seed(0x5eedL)
                  .check((low, high) -> assertTrue(low < 1 || high > 0)));
      assertThat(said).contains("low = 1, high = 0").doesNotContain("fails for any");
    } finally {
      System.clearProperty(property);
    }
  }

  private static int total(List<Integer> waits) {
    return waits.stream().mapToInt(Integer::intValue).sum();
  }

  /**
   * {@code PROPTASTIC_REDRAWS} says how many times each draw is drawn afresh: 0 checks none, so
   * names none, and more still name the note, which plays no part.
   */
  @Test
  void theRedrawsAreASetting() {
    var property = Settings.REDRAWS;
    try {
      System.setProperty(property, "0");
      assertThat(failure(ExplainTest::centsUnderAHundred)).doesNotContain("fails for any");
      System.setProperty(property, "200");
      assertThat(failure(ExplainTest::centsUnderAHundred)).contains("fails for any: note\n");
    } finally {
      System.clearProperty(property);
    }
  }

  /**
   * A note no greater than what the cents pass 100 by: at the counterexample, 100 cents, every
   * fresh note but 0 is assumed away. Only its simplest value, 0, is a try that counts.
   */
  private static void aNoteWithinWhatTheCentsPassBy() {
    forAll(integers().atLeast(0).atMost(1_000), integers().atLeast(0).atMost(1_000))
        .seed(0x5eedL)
        .check((cents, note) -> {
          assume(note <= cents - 100);
          assertTrue(cents < 100);
        });
  }

  /**
   * A fresh value assumed away is no try, not a try that passed: with one fresh draw, rejected, the
   * note's simplest value is the one try counted, and half of two, rounded up, is enough.
   */
  @Test
  void aFreshValueAssumedAwayIsLeftOutNotCountedAgainst() {
    var property = Settings.REDRAWS;
    try {
      System.setProperty(property, "1");
      var said = failure(ExplainTest::aNoteWithinWhatTheCentsPassBy);
      assertThat(said).contains("cents = 100, note = 0").contains("fails for any: cents, note\n");
    } finally {
      System.clearProperty(property);
    }
  }

  /**
   * With twenty fresh draws, each assumed away, the one try counted is fewer than half of them: too
   * few to say the note played no part.
   */
  @Test
  void tooFewCountedTriesDontNameADraw() {
    var property = Settings.REDRAWS;
    try {
      System.setProperty(property, "20");
      var said = failure(ExplainTest::aNoteWithinWhatTheCentsPassBy);
      assertThat(said).contains("cents = 100, note = 0").contains("fails for any: cents\n");
    } finally {
      System.clearProperty(property);
    }
  }

  private static void centsUnderAHundred() {
    forAll(integers().atLeast(0).atMost(1_000), strings())
        .seed(0x5eedL)
        .check((cents, note) -> assertTrue(cents < 100));
  }
}
