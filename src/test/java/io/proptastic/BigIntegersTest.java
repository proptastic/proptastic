package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** bigIntegers() and wide choices (decision 87). */
class BigIntegersTest {
  private static final BigInteger TWO_TO_100 = BigInteger.ONE.shiftLeft(100);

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

  private static List<BigInteger> drawn(Domain<BigInteger> domain) {
    var drawn = new ArrayList<BigInteger>();
    forAll(domain).tries(5_000).seed(0x5eedL).check(drawn::add);
    return drawn;
  }

  private static String failure(
      Domain<BigInteger> domain, java.util.function.Predicate<BigInteger> fails) {
    return assertThrows(
            PropertyFailure.class,
            () ->
                forAll(domain)
                    .tries(5_000)
                    .seed(0x5eedL)
                    .check(
                        number -> {
                          if (fails.test(number)) {
                            throw new AssertionError("fails on " + number);
                          }
                        }))
        .getMessage();
  }

  @Test
  void smallValuesAndTheEndsComeUpAsTheyDoForIntegers() {
    var values = drawn(bigIntegers());
    assertThat(values)
        .allMatch(
            number ->
                number.compareTo(BigIntegerDomain.LEAST) >= 0
                    && number.compareTo(BigIntegerDomain.MOST) <= 0);
    long small =
        values.stream()
            .filter(number -> number.abs().compareTo(BigInteger.valueOf(128)) <= 0)
            .count();
    assertThat(small).isGreaterThan(1_000);
    assertThat(values).contains(BigIntegerDomain.LEAST);
    assertThat(values).anyMatch(number -> number.bitLength() > 100);
  }

  @Test
  void aFailurePast2To100ShrinksToExactly2To100() {
    // the shrink quality the report asked for before Rust binds wide choices
    var message = failure(bigIntegers(), number -> number.compareTo(TWO_TO_100) >= 0);
    assertThat(message).contains("number = " + TWO_TO_100 + "\n");
    assertThat(message).contains(".example(new BigInteger(\"" + TWO_TO_100 + "\"))");
  }

  @Test
  void aFailureShrinksToZeroOrTheBoundNearestIt() {
    assertThat(failure(bigIntegers(), number -> true)).contains("number = 0\n");
    var big = BigInteger.ONE.shiftLeft(200);
    assertThat(failure(bigIntegers().atLeast(big), number -> true))
        .contains("number = " + big + "\n");
    assertThat(failure(bigIntegers(), number -> number.signum() < 0)).contains("number = -1\n");
  }

  @Test
  void boundsHoldAndAWideRangeTakesMoreChoices() {
    var huge = BigInteger.ONE.shiftLeft(300);
    assertThat(drawn(bigIntegers().atLeast(BigInteger.ZERO).atMost(huge)))
        .allMatch(number -> number.signum() >= 0 && number.compareTo(huge) <= 0);
    assertThat(drawn(bigIntegers().greaterThan(BigInteger.ZERO).lessThan(BigInteger.TEN)))
        .allMatch(number -> number.signum() > 0 && number.compareTo(BigInteger.TEN) < 0);
    assertThatThrownBy(() -> bigIntegers().atLeast(BigInteger.TEN).atMost(BigInteger.ONE))
        .hasMessageContaining("has no values");
  }

  @Test
  void exhaustivelyRunsEachValueOnce() {
    var seen = new ArrayList<BigInteger>();
    forAll(bigIntegers().atLeast(BigInteger.valueOf(-5)).atMost(BigInteger.valueOf(5)))
        .exhaustively()
        .allow("nondeterministic", "counts its checks")
        .check(seen::add);
    assertThat(seen).hasSize(11).doesNotHaveDuplicates().startsWith(BigInteger.ZERO);
  }
}
