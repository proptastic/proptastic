package io.proptastic.core;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * A finite {@code double} or {@code float} as the javadoc of JDK 19 and later specifies {@code
 * Double.toString} and {@code Float.toString}, on every JDK (decision 195). Before JDK 19 they
 * sometimes wrote a digit too many (JDK-4511638): on 17, 1e23 is {@code 9.999999999999999E22}.
 *
 * <p>The digits: of the decimals that round to the value, those of the fewest digits, or of one or
 * two where one is the fewest, and of those the closest, the even one on a tie. The layout: written
 * out from 10^-3 up to, not including, 10^7, else in E notation. The arithmetic is exact.
 */
final class ShortestDecimal {
  /** The most digits a shortest decimal of a double needs. */
  private static final int DOUBLE_DIGITS = 17;

  /** The most digits a shortest decimal of a float needs. */
  private static final int FLOAT_DIGITS = 9;

  /** A half, exactly: {@code BigDecimal.TWO} is from JDK 19, and the library runs on 17. */
  private static final BigDecimal HALF = new BigDecimal("0.5");

  private ShortestDecimal() {}

  /** {@code value} as JDK 19's {@code Double.toString} writes it. */
  static String of(double value) {
    if (!Double.isFinite(value) || value == 0) {
      // NaN, the infinities and the zeros every JDK writes alike
      return Double.toString(value);
    }
    var magnitude = Math.abs(value);
    var upper =
        magnitude == Double.MAX_VALUE
            ? exact(magnitude).add(exact(Math.ulp(magnitude)).multiply(HALF))
            : midpoint(magnitude, Math.nextUp(magnitude));
    var rounding =
        new Rounding(
            midpoint(magnitude, Math.nextDown(magnitude)),
            upper,
            (Double.doubleToRawLongBits(magnitude) & 1) == 0);
    return sign(value < 0) + laidOut(chosen(exact(magnitude), rounding, DOUBLE_DIGITS));
  }

  /** {@code value} as JDK 19's {@code Float.toString} writes it. */
  static String of(float value) {
    if (!Float.isFinite(value) || value == 0) {
      // NaN, the infinities and the zeros every JDK writes alike
      return Float.toString(value);
    }
    var magnitude = Math.abs(value);
    var upper =
        magnitude == Float.MAX_VALUE
            ? exact(magnitude).add(exact(Math.ulp(magnitude)).multiply(HALF))
            : midpoint(magnitude, Math.nextUp(magnitude));
    var rounding =
        new Rounding(
            midpoint(magnitude, Math.nextDown(magnitude)),
            upper,
            (Float.floatToRawIntBits(magnitude) & 1) == 0);
    return sign(value < 0) + laidOut(chosen(exact(magnitude), rounding, FLOAT_DIGITS));
  }

  /**
   * The decimals that round to a value, to nearest with ties to even: those strictly between the
   * midpoints with its neighbours, and the midpoints too when its significand is even.
   */
  private record Rounding(BigDecimal lower, BigDecimal upper, boolean evenTakesTies) {
    boolean holds(BigDecimal decimal) {
      var fromLower = decimal.compareTo(lower);
      var toUpper = decimal.compareTo(upper);
      return evenTakesTies ? fromLower >= 0 && toUpper <= 0 : fromLower > 0 && toUpper < 0;
    }
  }

  /**
   * The decimal printed for {@code exact}: the fewest digits that round back, then the closest of
   * that many, or of one or two digits where one would do. Any decimal near enough to a value
   * rounds back with {@code most} digits, so the search ends there.
   */
  private static BigDecimal chosen(BigDecimal exact, Rounding rounding, int most) {
    for (int length = 1; length < most; length++) {
      if (rounding.holds(toward(exact, length, RoundingMode.FLOOR))
          || rounding.holds(toward(exact, length, RoundingMode.CEILING))) {
        return closest(exact, rounding, Math.max(length, 2));
      }
    }
    return closest(exact, rounding, most);
  }

  /**
   * Of the decimals of {@code length} digits either side of {@code exact}, the closest that rounds
   * back, the one whose last digit is even on a tie. At least one rounds back: a shorter decimal
   * that does lies beyond the one on its side.
   */
  private static BigDecimal closest(BigDecimal exact, Rounding rounding, int length) {
    var below = toward(exact, length, RoundingMode.FLOOR);
    var above = toward(exact, length, RoundingMode.CEILING);
    if (!rounding.holds(above)) {
      return below;
    }
    if (!rounding.holds(below)) {
      return above;
    }
    var order = exact.subtract(below).compareTo(above.subtract(exact));
    if (order != 0) {
      return order < 0 ? below : above;
    }
    return below.unscaledValue().testBit(0) ? above : below;
  }

  private static BigDecimal toward(BigDecimal exact, int length, RoundingMode mode) {
    return exact.round(new MathContext(length, mode));
  }

  /** {@code 0.001} and {@code 9999999.0} written out; {@code 1.0E-4} and {@code 1.0E7} not. */
  private static String laidOut(BigDecimal decimal) {
    var stripped = decimal.stripTrailingZeros();
    var digits = stripped.unscaledValue().toString();
    var exponent = digits.length() - stripped.scale() - 1;
    if (exponent >= -3 && exponent < 7) {
      return writtenOut(digits, exponent);
    }
    var rest = digits.length() == 1 ? "0" : digits.substring(1);
    return digits.charAt(0) + "." + rest + "E" + exponent;
  }

  /** The digits, the first at 10^{@code exponent}, with at least one after the point. */
  private static String writtenOut(String digits, int exponent) {
    if (exponent < 0) {
      return "0." + "0".repeat(-exponent - 1) + digits;
    }
    var whole = exponent + 1;
    if (digits.length() <= whole) {
      return digits + "0".repeat(whole - digits.length()) + ".0";
    }
    return digits.substring(0, whole) + "." + digits.substring(whole);
  }

  private static BigDecimal midpoint(double one, double other) {
    return exact(one).add(exact(other)).multiply(HALF);
  }

  private static BigDecimal exact(double value) {
    return new BigDecimal(value);
  }

  private static String sign(boolean negative) {
    return negative ? "-" : "";
  }
}
