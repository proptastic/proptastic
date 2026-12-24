package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import io.proptastic.core.Show;
import java.math.BigInteger;
import java.util.List;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * How a failure writes a number at or near its type's bound, {@code Long.MAX_VALUE}, and that
 * number's pin line, compared with the contract's own model of the rule (decision 188): a program
 * whose promises are proved, which {@code scripts/fetch-serve.sh} fetches and {@code
 * contract/serve/SHA256SUMS} pins.
 *
 * <p>There's no such program for Windows or an Intel Mac, so these are skipped where {@code
 * PROPTASTIC_TEST_SERVE} doesn't give its path. CI on Linux gives it, and there one that isn't
 * given fails them.
 */
class BoundNamesTest {
  private static final String SERVE = System.getenv().getOrDefault("PROPTASTIC_TEST_SERVE", "");

  /** Every number of 16 bits or fewer has five digits or fewer, so it's never named. */
  private static final String DECIMAL = "8 and 16 bits stay decimal";

  /** {@code off} is no path: a mutation run says it, as asking a model for every mutant is slow. */
  @BeforeEach
  void serveIsGiven() {
    var required = System.getenv("CI") != null && System.getProperty("os.name").equals("Linux");
    if (SERVE.isEmpty() && required) {
      throw new IllegalStateException(
          "CI on Linux gives PROPTASTIC_TEST_SERVE, the path scripts/fetch-serve.sh prints");
    }
    assumeTrue(
        !SERVE.isEmpty() && !SERVE.equals("off"),
        "PROPTASTIC_TEST_SERVE names no serve: sh scripts/fetch-serve.sh"
            + " contract/serve/SHA256SUMS");
  }

  /**
   * Numbers a mistake hides near, in a signed type of {@code bits}: each bound and 120 past it,
   * three either side of each power of two from 2^14, with either sign, and where five digits
   * become six. Drawn evenly, a number almost never lands on one.
   */
  private static <N> List<N> edges(int bits, Function<BigInteger, N> number) {
    var past = BigInteger.ONE.shiftLeft(bits - 1);
    var near = LongStream.rangeClosed(1, 121).mapToObj(BigInteger::valueOf).map(past::subtract);
    var powers =
        IntStream.range(14, bits)
            .mapToObj(BigInteger.ONE::shiftLeft)
            .flatMap(BoundNamesTest::around);
    var digits = LongStream.rangeClosed(99_990, 100_010).mapToObj(BigInteger::valueOf);
    return Stream.of(near, powers, digits)
        .flatMap(Function.identity())
        .flatMap(edge -> Stream.of(edge, edge.negate(), edge.not()))
        .filter(edge -> edge.bitLength() < bits)
        .distinct()
        .map(number)
        .toList();
  }

  private static Stream<BigInteger> around(BigInteger power) {
    return LongStream.rangeClosed(-3, 3).mapToObj(BigInteger::valueOf).map(power::add);
  }

  /** How a failure shows {@code number}, and how its pin line writes it. */
  private static List<String> written(Object number) {
    return List.of(Show.of(number), Show.source(number).orElseThrow());
  }

  private static Property1<Integer> ints() {
    var edges = edges(32, BigInteger::intValueExact);
    return forAll(oneOf(integers(), elements(edges)).named("n")).tries(10_000);
  }

  private static Model model(String type) {
    return command(SERVE, "decision-188", "java", type);
  }

  @Test
  void aByteIsWrittenAsTheContractSays() {
    forAll(integers().atLeast(Byte.MIN_VALUE).atMost(Byte.MAX_VALUE).map(Integer::byteValue))
        .tries(10_000)
        .unreachable("bound", DECIMAL)
        .unreachable("hex", DECIMAL)
        .follows(model("byte"), BoundNamesTest::written);
  }

  @Test
  void aShortIsWrittenAsTheContractSays() {
    var shorts =
        integers().atLeast(Short.MIN_VALUE).atMost(Short.MAX_VALUE).map(Integer::shortValue);
    forAll(oneOf(shorts, elements(edges(16, BigInteger::shortValueExact))))
        .tries(10_000)
        .unreachable("bound", DECIMAL)
        .unreachable("hex", DECIMAL)
        .follows(model("short"), BoundNamesTest::written);
  }

  @Test
  void anIntIsWrittenAsTheContractSays() {
    ints().follows(model("int"), BoundNamesTest::written);
  }

  @Test
  void aLongIsWrittenAsTheContractSays() {
    forAll(oneOf(longs(), elements(edges(64, BigInteger::longValueExact))))
        .tries(10_000)
        .follows(model("long"), BoundNamesTest::written);
  }

  /**
   * The tests above can fail: a mistake in one number, named from 100 away where the rule stops at
   * 99, is found and shrunk to that number.
   */
  @Test
  void aNumberNamedFromAHundredAwayIsCaught() {
    var named = List.of("Integer.MAX_VALUE - 100", "Integer.MAX_VALUE - 100");
    assertThatThrownBy(() ->
            ints()
                .seed(1)
                .follows(
                    model("int"),
                    number -> number == Integer.MAX_VALUE - 100 ? named : written(number)))
        .hasMessageContaining("shrunk counterexample: n = 2147483547\n");
  }
}
