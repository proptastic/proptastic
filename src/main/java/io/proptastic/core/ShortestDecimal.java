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
    var rounding =
        new Rounding(
            midpoint(magnitude, Math.nextDown(magnitude)),
            exact(magnitude).add(exact(Math.ulp(magnitude)).multiply(HALF)),
            (Double.doubleToRawLongBits(magnitude) & 1) == 0);
    return sign(magnitude != value) + laidOut(chosen(exact(magnitude), rounding));
  }

  /** {@code value} as JDK 19's {@code Float.toString} writes it. */
  static String of(float value) {
    if (!Float.isFinite(value) || value == 0) {
      // NaN, the infinities and the zeros every JDK writes alike
      return Float.toString(value);
    }
    var magnitude = Math.abs(value);
    var rounding =
        new Rounding(
            midpoint(magnitude, Math.nextDown(magnitude)),
            exact(magnitude).add(exact(Math.ulp(magnitude)).multiply(HALF)),
            (Float.floatToRawIntBits(magnitude) & 1) == 0);
    return sign(magnitude != value) + laidOut(chosen(exact(magnitude), rounding));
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
   * that many, or of one or two digits where one would do. A decimal of 17 digits, 9 for a float,
   * always rounds back, so the search ends.
   */
  private static BigDecimal chosen(BigDecimal exact, Rounding rounding) {
    var length = 1;
    while (!rounding.holds(toward(exact, length, RoundingMode.FLOOR))
        && !rounding.holds(toward(exact, length, RoundingMode.CEILING))) {
      length++;
    }
    return closest(exact, rounding, Math.max(length, 2));
  }

  /**
   * Of the decimals of {@code length} digits either side of {@code exact}, the nearer, the one
   * whose last digit is even on a tie, if it rounds back, else the other. One of them does: a
   * shorter decimal that rounds back lies beyond the one on its side. Only the one below can be
   * nearer and not round back: the decimals that do reach no further below a value than above it,
   * and half as far below a power of two.
   */
  private static BigDecimal closest(BigDecimal exact, Rounding rounding, int length) {
    var below = toward(exact, length, RoundingMode.FLOOR);
    var above = toward(exact, length, RoundingMode.CEILING);
    var order = exact.subtract(below).compareTo(above.subtract(exact));
    // BigDecimal.compareTo says -1, 0 or 1
    var belowIsNearer =
        switch (order) {
          case -1 -> true;
          case 1 -> false;
          default -> !below.unscaledValue().testBit(0);
        };
    return belowIsNearer && rounding.holds(below) ? below : above;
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
