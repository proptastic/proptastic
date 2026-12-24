package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.math.BigInteger;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * An amount is moved from a number to the next before shrinking is stuck (decision 212): numbers
 * whose sum must stay above a limit went down a little each round until the budget was spent.
 */
class MoveSoonerTest {
  private static final BigInteger MOST = BigInteger.valueOf(Long.MAX_VALUE);

  private static boolean fits(List<Long> longs) {
    var sum = longs.stream().map(BigInteger::valueOf).reduce(BigInteger.ZERO, BigInteger::add);
    return sum.compareTo(MOST) <= 0;
  }

  @ParameterizedTest
  @ValueSource(longs = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19})
  void aSumPastTheMostEndsAtOneAndTheMost(long seed) {
    var failure =
        catchThrowable(() ->
            forAll(lists(longs())).seed(seed).check(longs -> assertThat(fits(longs)).isTrue()));
    assertThat(failure).hasMessageContaining("[1, Long.MAX_VALUE]");
  }
}
