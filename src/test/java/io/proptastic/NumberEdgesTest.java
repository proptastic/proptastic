package io.proptastic;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.*;
import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.core.Choices;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

/**
 * The edges the edge survey added to numbers and bytes (decisions 145, 148, 149, 157 and 158): each
 * drawn at random, and each where its domain's range holds it.
 */
class NumberEdgesTest {
  private static <T> List<T> drawn(Domain<T> domain, int count) {
    var random = new SplittableRandom(11);
    var out = new ArrayList<T>();
    for (int at = 0; at < count; at++) {
      out.add(new Source(Choices.random(random.split())).draw(domain));
    }
    return out;
  }

  @Test
  void wholeNumbersDrawTheWidthsInRangeButNotTheirEnds() {
    var ints = drawn(integers(), 20_000);
    assertThat(ints)
        .contains(127, 128, -128, -129, 255, 256, 32_767, 32_768, -32_768, -32_769, 65_535, 65_536);
    var longs = drawn(longs(), 40_000);
    for (long width : Whole.WIDTHS) {
      assertThat(longs).as("%d", width).contains(width);
    }
    var naturals = drawn(integers().atLeast(0), 20_000);
    assertThat(naturals).contains(127, 128, 65_536).allMatch(number -> number >= 0);
    // a width .excluding left out is never drawn
    assertThat(drawn(integers().excluding(128), 20_000)).doesNotContain(128).contains(127);
    // and a short draws those in its range
    assertThat(drawn(any(short.class), 20_000)).contains((short) 256, (short) -129);
  }

  @Test
  void aWidthIsThePlainChoiceThatValueTakes() {
    // nothing in a replay is new: the choice that draws 128 is 128's as ever
    assertThat(DomainsTest.at(integers(), 255)).isEqualTo(128);
    assertThat(integers().plainChoices(128)).containsExactly(255);
  }

  @Test
  void bigIntegersDrawTheWidthsWithinTheirBounds() {
    var drawn = drawn(bigIntegers(), 40_000);
    for (long width : Whole.WIDTHS) {
      assertThat(drawn).as("%d", width).contains(BigInteger.valueOf(width));
    }
    var bounded =
        drawn(bigIntegers().atLeast(BigInteger.ZERO).atMost(BigInteger.valueOf(300)), 20_000);
    assertThat(bounded).contains(BigInteger.valueOf(255), BigInteger.valueOf(256));
    assertThat(bounded).allMatch(number -> number.signum() >= 0 && number.intValue() <= 300);
  }

  @Test
  void doublesAndFloatsDrawTheFiniteEdgesInRange() {
    var doubles = drawn(doubles(), 40_000);
    for (double edge : DoubleDomain.FINITE_EDGES) {
      assertThat(doubles).as("%s", edge).contains(edge);
    }
    assertThat(drawn(doubles().finite(), 20_000)).contains(0.1, 4.35, 1.0E7);
    var unit = drawn(doubles().atLeast(0).atMost(1), 20_000);
    assertThat(unit).contains(0.1, 0.29, 0.49999999999999994, Double.MIN_NORMAL, 0.001);
    assertThat(unit).doesNotContain(-0.1, 1.15).allMatch(number -> number >= 0 && number <= 1);
    var floats = drawn(floats(), 40_000);
    assertThat(floats)
        .contains(0.1f, -4.35f, 0.49999997f, 16_777_216f, 16_777_218f, Float.MIN_NORMAL);
    assertThat(0.49999997f).isEqualTo(Math.nextDown(0.5f));
  }

  @Test
  void aDomainWithNoFiniteEdgeInRangeDrawsNoFlagForThem() {
    // 1,000 and up holds none but 1.0E7: a range above it draws exactly as before
    assertThat(DomainsTest.at(doubles().atLeast(2.0E7), 0, 0)).isEqualTo(2.0E7);
    assertThat(drawn(doubles().atLeast(2.0E7).atMost(3.0E7), 2_000))
        .allMatch(number -> number >= 2.0E7);
  }

  @Test
  void bytesDrawTheInvalidUtf8ThatFitsTheirSize() {
    var hex = HexFormat.of();
    var drawn = drawn(bytes(), 20_000).stream().map(hex::formatHex).toList();
    assertThat(drawn).contains("c0af", "eda080", "e282", "80", "efbbbf", "f4908080");
    var short2 = drawn(bytes().ofSize(atMost(2)), 20_000).stream().map(hex::formatHex).toList();
    assertThat(short2).contains("c0af", "e282", "80").doesNotContain("eda080", "f4908080");
  }

  @Test
  void decimalsDrawTiesFurtherAlongBelowThemNegativeAndAtANegativeScale() {
    var drawn = drawn(decimals().places(4), 40_000);
    assertThat(drawn)
        .anyMatch(
            value ->
                value.scale() == 4
                    && value.unscaledValue().mod(BigInteger.TEN).intValue() == 5
                    && value.scale() >= 3)
        .anyMatch(value -> value.toPlainString().endsWith("499"))
        .anyMatch(
            value ->
                value.signum() < 0
                    && value.unscaledValue().abs().mod(BigInteger.TEN).intValue() == 5)
        .anyMatch(value -> value.scale() == -2);
    var edge = new BigDecimal("1.2");
    var places4 = decimals().places(4);
    assertThat(DecimalEdges.of(4, edge, 0, places4)).isEqualTo(new BigDecimal("1.205"));
    assertThat(DecimalEdges.of(4, edge, 1, places4)).isEqualTo(new BigDecimal("1.2005"));
    assertThat(DecimalEdges.of(5, edge, 0, places4)).isEqualTo(new BigDecimal("1.2499"));
    assertThat(DecimalEdges.of(6, edge, 0, places4)).isEqualTo(new BigDecimal("-1.25"));
    assertThat(DecimalEdges.of(7, new BigDecimal("1"), 0, places4))
        .isEqualTo(new BigDecimal("1E+2"));
    assertThat(DecimalEdges.of(5, new BigDecimal("-1.2"), 0, places4))
        .isEqualTo(new BigDecimal("-1.2499"));
    // past its places or its bounds, an edge is the value drawn
    assertThat(DecimalEdges.of(4, edge, 0, decimals().places(2))).isEqualTo(edge);
    assertThat(DecimalEdges.of(7, edge, 0, decimals().atMost(BigDecimal.TEN))).isEqualTo(edge);
  }

  /** What {@code domain} draws where each lean picks as {@code leans} says, then {@code draws}. */
  private static <T> T leaning(Domain<T> domain, int[] leans, long... draws) {
    return new Source(new Scripted(leans, draws)).draw(domain);
  }

  @Test
  void aWholeNumberLeansToItsNearEndOrAWidthEachInTurn() {
    assertThat(leaning(integers(), new int[] {0})).isEqualTo(Integer.MAX_VALUE);
    assertThat(leaning(integers(), new int[] {1, 0})).isEqualTo(127);
    assertThat(leaning(integers(), new int[] {1, 11})).isEqualTo(65_536);
    assertThat(leaning(integers(), new int[] {-1})).isEqualTo(1);
    // with no near end, the widths are the only lean
    assertThat(leaning(integers().atLeast(1).atMost(10_000), new int[] {0, 3})).isEqualTo(256);
    // a width at an end is the end's, and none past the range
    assertThat(leaning(integers().atLeast(127).atMost(1_000), new int[] {0, 0})).isEqualTo(128);
    assertThat(leaning(integers().atLeast(255).atMost(256), new int[] {0, 0}, 0)).isEqualTo(255);
    // a width left out is no width, and a domain left so keeps the rest
    assertThat(leaning(integers().excluding(128), new int[] {1, 1})).isEqualTo(-128);
    assertThat(leaning(longs(), new int[] {1, 23})).isEqualTo(-9_007_199_254_740_993L);
  }

  @Test
  void aWholeNumberDrawsAWidthOneTryInSixteenAndItsNearEndAsOften() {
    var ints = drawn(integers(), 40_000);
    var widths = java.util.Arrays.stream(Whole.WIDTHS).limit(12).boxed().toList();
    double width = ints.stream().filter(number -> widths.contains((long) number)).count() / 4e4;
    double near = ints.stream().filter(number -> number == Integer.MAX_VALUE).count() / 4e4;
    assertThat(width).isCloseTo(1.0 / 16, org.assertj.core.data.Offset.offset(0.01));
    assertThat(near).isCloseTo(1.0 / 16, org.assertj.core.data.Offset.offset(0.01));
  }

  @Test
  void aBigIntegersIndexIsTheValuesPlaceInItsOrder() {
    var domains =
        List.of(
            bigIntegers().atLeast(BigInteger.valueOf(-5)).atMost(BigInteger.valueOf(40)),
            bigIntegers().atLeast(BigInteger.valueOf(-40)).atMost(BigInteger.valueOf(5)),
            bigIntegers().atLeast(BigInteger.TEN).atMost(BigInteger.valueOf(30)),
            bigIntegers().atLeast(BigInteger.valueOf(-30)).atMost(BigInteger.valueOf(-10)));
    for (var domain : domains) {
      var big = domain;
      for (long index = 0; index <= 20; index++) {
        var at = big.at(BigInteger.valueOf(index));
        assertThat(big.indexOf(at)).as("%s at %d", big.shape(), index).isEqualTo(index);
      }
    }
  }

  @Test
  void aBigIntegerLeansToTheWidthsBetweenItsEndsByIndex() {
    var from127 = bigIntegers().atLeast(BigInteger.valueOf(127)).atMost(BigInteger.valueOf(1000));
    assertThat(leaning(from127, new int[] {1})).isEqualTo(BigInteger.valueOf(255));
    // the first width, 128, where a draw of 0 would give the least, 127
    assertThat(leaning(from127, new int[] {0}, 0)).isEqualTo(BigInteger.valueOf(128));
    var pair = bigIntegers().atLeast(BigInteger.valueOf(255)).atMost(BigInteger.valueOf(256));
    assertThat(leaning(pair, new int[] {0}, 0)).isEqualTo(BigInteger.valueOf(255));
  }

  @Test
  void bytesDrawOnlyTheFixedEdgesTheirLeastSizeAllows() {
    var hex = HexFormat.of();
    var drawn = drawn(bytes().ofSize(atLeast(2)), 20_000).stream().map(hex::formatHex).toList();
    assertThat(drawn).contains("c0af", "e282").doesNotContain("80");
  }

  @Test
  void aFiniteEdgeAtEitherEndOfARangeIsOneOfItsEdges() {
    // [0.2, 0.3] holds 0.2, 0.3 and 0.29, in that order: every flag and choice 1 picks 0.3
    assertThat(leaning(doubles().atLeast(0.2).atMost(0.3), new int[] {})).isEqualTo(0.3);
    assertThat(leaning(floats().atLeast(0.2f).atMost(0.3f), new int[] {})).isEqualTo(0.3f);
    // a range with none draws no flag, so the 1s are the number's
    assertThat(leaning(floats().atLeast(2.0E7f).atMost(3.0E7f), new int[] {}))
        .isBetween(2.0E7f, 3.0E7f);
  }

  @Test
  void aTieFurtherAlongIsTheOnlyEdgeThatDrawsItsPlace() {
    var random = new SplittableRandom(13);
    int further = 0;
    for (int at = 0; at < 20_000; at++) {
      var choices = Choices.random(random.split());
      new Source(choices).draw(decimals().places(4));
      var drawn = choices.drawn();
      if (drawn.value(0) != 1) {
        continue;
      }
      int room = DecimalEdges.further(BigDecimal.valueOf(1, (int) drawn.value(2)), 4);
      boolean place = drawn.value(1) == DecimalEdges.FURTHER && room > 0;
      assertThat(drawn.size()).isEqualTo(place ? 5 : 4);
      if (place) {
        further++;
        assertThat(drawn.bounds()[4]).isEqualTo(room - 1L);
      }
    }
    assertThat(further).isPositive();
  }

  @Test
  void decimalsKnowTheirRoomAndWhatTheyHold() {
    assertThat(DecimalEdges.further(new BigDecimal("1.2"), 4)).isEqualTo(2);
    assertThat(DecimalEdges.further(new BigDecimal("1"), 4)).isEqualTo(3);
    assertThat(DecimalEdges.further(new BigDecimal("1.234"), 4)).isZero();
    assertThat(DecimalEdges.further(new BigDecimal("1.2345"), 4)).isZero();
    var places4 = decimals().places(4);
    assertThat(places4.holds(BigDecimal.ONE)).isTrue();
    assertThat(places4.holds(new BigDecimal("1E+2"))).isFalse();
    assertThat(places4.holdsAnyScale(new BigDecimal("1E+2"))).isTrue();
    assertThat(places4.holdsAnyScale(new BigDecimal(Long.MAX_VALUE).movePointLeft(4))).isTrue();
    assertThat(
            places4.holdsAnyScale(
                new BigDecimal(BigInteger.valueOf(Long.MAX_VALUE).add(BigInteger.ONE), 4)))
        .isFalse();
    // a tie of zero is a positive half
    assertThat(DecimalEdges.of(4, BigDecimal.ZERO, 0, places4)).isEqualTo(new BigDecimal("0.05"));
  }
}
