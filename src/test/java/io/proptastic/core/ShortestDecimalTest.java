package io.proptastic.core;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/// A double or float prints as JDK 19's `Double.toString` and `Float.toString` write it, on every
/// JDK (decision 195). The tests run on 17, whose own `toString` writes a digit too many for some
/// values, so they check the contract's goldens and a reference worked out here from the javadoc's
/// rule, which asks the JDK only whether a decimal reads back.
class ShortestDecimalTest {
  private static final JsonNode GOLDEN = read().get("scalars").get("printed").get("golden");

  @Test
  void everyGoldenPrintsAsTheContractSays() {
    var wrong = new ArrayList<String>();
    for (var golden : GOLDEN.values()) {
      var bits = golden.get("bits").asString().substring(2);
      var shown =
          golden.get("scalar").asString().equals("f64")
              ? Show.of(Double.longBitsToDouble(Long.parseUnsignedLong(bits, 16)))
              : Show.of(Float.intBitsToFloat(Integer.parseUnsignedInt(bits, 16)));
      if (!shown.equals(golden.get("text").asString())) {
        wrong.add(bits + " printed " + shown + ", not " + golden.get("text").asString());
      }
    }
    assertThat(wrong).isEmpty();
    assertThat(GOLDEN.size()).isGreaterThanOrEqualTo(40);
  }

  @Test
  void whatJava17WroteLongIsShortest() {
    assertEquals("1.0E23", Show.of(1.0E23));
    assertEquals("9.9E-323", Show.of(Double.longBitsToDouble(0x14)));
    assertEquals("1.1754944E-38", Show.of(Float.MIN_NORMAL));
  }

  @Test
  void whatEveryJdkWritesAlikeIsItsToString() {
    assertEquals("NaN", ShortestDecimal.of(Float.NaN));
    assertEquals("Infinity", ShortestDecimal.of(Float.POSITIVE_INFINITY));
    assertEquals("-Infinity", ShortestDecimal.of(Float.NEGATIVE_INFINITY));
    assertEquals("NaN", ShortestDecimal.of(Double.NaN));
    assertEquals("-Infinity", ShortestDecimal.of(Double.NEGATIVE_INFINITY));
    assertEquals("0.0", ShortestDecimal.of(0.0));
    assertEquals("-0.0", ShortestDecimal.of(-0.0));
    assertEquals("0.0", ShortestDecimal.of(0.0f));
    assertEquals("-0.0", ShortestDecimal.of(-0.0f));
  }

  /// A tie between two shortest decimals takes the even last digit, whichever side it's on.
  @Test
  void aTieTakesTheEvenDigit() {
    assertEquals("2.4414062E-4", ShortestDecimal.of(Float.intBitsToFloat(0x39800000)));
    var halfwayAboveEven = Float.intBitsToFloat(0x49800006);
    assertEquals(1048576.75, halfwayAboveEven);
    assertEquals("1048576.8", ShortestDecimal.of(halfwayAboveEven));
    assertEquals("-1048576.8", ShortestDecimal.of(-halfwayAboveEven));
  }

  /// A value whose shortest decimal is the midpoint with its neighbour takes it only when its
  /// significand is even, as rounding to nearest gives a tie to the even one.
  @Test
  void aMidpointBelongsToTheEvenNeighbour() {
    assertEquals("7.0E22", ShortestDecimal.of(Double.longBitsToDouble(0x44ADA56A4B0835C0L)));
    assertEquals(
        "6.9999999999999996E22", ShortestDecimal.of(Double.longBitsToDouble(0x44ADA56A4B0835BFL)));
    assertEquals("3.0E10", ShortestDecimal.of(Float.intBitsToFloat(0x50DF8476)));
    assertEquals("2.9999999E10", ShortestDecimal.of(Float.intBitsToFloat(0x50DF8475)));
  }

  /// Below a power of two the decimals that round back reach half as far as above it, so the nearer
  /// of two can be the one that doesn't.
  @Test
  void everyPowerOfTwoPrintsByTheRule() {
    for (int exponent = -1074; exponent <= 1023; exponent++) {
      printsByTheRule(Math.scalb(1.0, exponent));
    }
    for (int exponent = -149; exponent <= 127; exponent++) {
      floatPrintsByTheRule(Math.scalb(1.0f, exponent));
    }
  }

  @Test
  void aPinLineWritesTheSameDigits() {
    assertEquals(Optional.of("1.0E23"), Show.source(1.0E23));
    assertEquals(Optional.of("1.1754944E-38f"), Show.source(Float.MIN_NORMAL));
  }

  @Test
  void anyDoublePrintsTheDigitsTheRuleChoosesLaidOutAsJavaLaysThemOut() {
    forAll(longs()).tries(3_000).check(bits -> printsByTheRule(Double.longBitsToDouble(bits)));
    forAll(doubles()).tries(1_000).check(ShortestDecimalTest::printsByTheRule);
  }

  @Test
  void anyFloatPrintsTheDigitsTheRuleChoosesLaidOutAsJavaLaysThemOut() {
    forAll(integers()).tries(3_000).check(bits -> floatPrintsByTheRule(Float.intBitsToFloat(bits)));
    forAll(floats()).tries(1_000).check(ShortestDecimalTest::floatPrintsByTheRule);
  }

  private static void printsByTheRule(double number) {
    if (Double.isFinite(number) && number != 0) {
      var printed = ShortestDecimal.of(number);
      assertEquals(number, Double.parseDouble(printed), printed);
      var expected = chosen(new BigDecimal(Math.abs(number)), 17, readsBack(number));
      assertThat(new BigDecimal(printed).abs()).isEqualByComparingTo(expected);
      assertLaidOut(printed);
    }
  }

  private static void floatPrintsByTheRule(float number) {
    if (Float.isFinite(number) && number != 0) {
      var printed = ShortestDecimal.of(number);
      assertEquals(number, Float.parseFloat(printed), printed);
      var expected = chosen(new BigDecimal(Math.abs(number)), 9, readsBack(number));
      assertThat(new BigDecimal(printed).abs()).isEqualByComparingTo(expected);
      assertLaidOut(printed);
    }
  }

  private static Predicate<BigDecimal> readsBack(double number) {
    return decimal -> Double.parseDouble(decimal.toString()) == Math.abs(number);
  }

  private static Predicate<BigDecimal> readsBack(float number) {
    return decimal -> Float.parseFloat(decimal.toString()) == Math.abs(number);
  }

  /// The javadoc's rule: the fewest digits that read back, or one or two where one would do, then
  /// the closest of those that read back, the even one on a tie.
  private static BigDecimal chosen(BigDecimal exact, int most, Predicate<BigDecimal> readsBack) {
    var length = 1;
    while (length < most && around(exact, length).stream().noneMatch(readsBack)) {
      length++;
    }
    var candidates = around(exact, Math.max(length, 2)).stream().filter(readsBack).toList();
    var best = candidates.get(0);
    for (var candidate : candidates) {
      var order = candidate.subtract(exact).abs().compareTo(best.subtract(exact).abs());
      if (order < 0 || (order == 0 && !candidate.unscaledValue().testBit(0))) {
        best = candidate;
      }
    }
    return best;
  }

  private static List<BigDecimal> around(BigDecimal exact, int length) {
    return List.of(
        exact.round(new MathContext(length, RoundingMode.FLOOR)),
        exact.round(new MathContext(length, RoundingMode.CEILING)));
  }

  /// Written out from 10^-3 up to, not including, 10^7, with a digit after the point; else one
  /// digit, a point, the rest or `0`, `E` and the exponent.
  private static void assertLaidOut(String printed) {
    var magnitude = new BigDecimal(printed).abs();
    var plain =
        magnitude.compareTo(new BigDecimal("0.001")) >= 0
            && magnitude.compareTo(BigDecimal.TEN.pow(7)) < 0;
    var pattern = plain ? "-?(0|[1-9]\\d*)\\.(0|\\d*[1-9])" : "-?[1-9]\\.(0|\\d*[1-9])E-?[1-9]\\d*";
    assertThat(printed).matches(pattern);
  }

  private static JsonNode read() {
    try {
      var text = Files.readString(Path.of("contract/v1.json"), StandardCharsets.UTF_8);
      return JsonMapper.shared().readTree(text);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
