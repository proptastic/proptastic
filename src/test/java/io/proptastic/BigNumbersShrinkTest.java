package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import io.proptastic.core.Choices;
import io.proptastic.core.Settings;
import io.proptastic.core.Shrinker;
import io.proptastic.core.TypedChoices;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Optional;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Big numbers shrink all the way within the budget (decision 215). */
class BigNumbersShrinkTest {
  /**
   * Halving a wide number's choices tries as many negative numbers as positive, and each negative
   * one passes, so from seed 0 it stopped at 9223372036854774840 and stepped down two at a time.
   */
  @ParameterizedTest
  @ValueSource(longs = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19})
  void aBigNumberPastALimitEndsAtTheLimit(long seed) {
    var limit = BigInteger.valueOf(1_000);
    var failure =
        catchThrowable(() ->
            forAll(bigIntegers())
                .seed(seed)
                .check(number -> assertThat(number.compareTo(limit)).isNegative()));
    assertThat(failure).hasMessageContaining("new BigInteger(\"1000\")");
  }

  private record Priced(int low, int high, BigDecimal price) {}

  private static final Domain<Priced> PRICED =
      domain(
          integers().atLeast(0).atMost(5_000),
          integers().atLeast(0).atMost(5_000),
          decimals(),
          Priced::new);

  /** Two numbers side by side, which go down a step a round, and a price above 2.5. */
  private static boolean fails(Priced it) {
    return Math.abs(it.low() - it.high()) == 1
        && it.low() >= 100
        && it.price().compareTo(new BigDecimal("2.5")) > 0;
  }

  /**
   * An edge is drawn plainly before shrinking is stuck: the two numbers still have further to go
   * when the budget ends, and a price found at an edge has shrunk past the edges by then.
   */
  @Test
  void anEdgeShrinksPastTheEdgesWhileOtherNumbersStillGoDown() {
    var shrunk = Shrinker.shrinkRelated(edged(), BigNumbersShrinkTest::ran, Settings.SHRINK_BUDGET);
    var ended = new Source(Choices.replay(shrunk.choices())).draw(PRICED);
    assertThat(ended.price()).isEqualTo("3");
    assertThat(ended.low()).isGreaterThan(100);
  }

  /** 4,000 and 4,001, then the first price drawn at an edge above 2.5. */
  private static TypedChoices edged() {
    var random = new SplittableRandom(1);
    while (true) {
      var source = Choices.random(random.split());
      var price = new Source(source).draw(decimals());
      if (source.drawn().edged() && price.compareTo(new BigDecimal("2.5")) > 0) {
        var text = "4000/5000 4001/5000 " + source.drawn().text();
        return ran(TypedChoices.parse(text)).orElseThrow();
      }
    }
  }

  /** What {@code candidate} drew, where it fails. */
  private static Optional<TypedChoices> ran(TypedChoices candidate) {
    var source = Choices.spanned(candidate);
    try {
      return fails(new Source(source).draw(PRICED))
          ? Optional.of(source.drawn())
          : Optional.empty();
    } catch (Choices.Overrun | Source.Rejected rejected) {
      return Optional.empty();
    }
  }
}
