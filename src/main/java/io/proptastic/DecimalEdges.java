package io.proptastic;

import java.math.BigDecimal;
import java.math.BigInteger;

/// A decimal domain's edges, each made from a value it drew, so it stays within the domain: zero at
/// the most places; a tie, halfway between two values at one place more, where rounding modes
/// differ; the value's digits at the most places; the value at one place more, equal by `compareTo`
/// but not by `equals`, as `1.0` and `1.00` are; a tie further along, at a place from two past the
/// value's own to the most; just below the tie, `1.2499`; the tie with its sign turned; and the
/// value's digits at a scale of -2, `1E+2`, whose `toString` is scientific (decision 158). An edge
/// the domain can't hold is the value drawn.
final class DecimalEdges {
  private DecimalEdges() {}

  static final int KINDS = 8;

  /// The kind a tie further along is, which draws its place.
  static final int FURTHER = 4;

  /// The scale the last kind writes the value's digits at.
  static final int NEGATIVE_SCALE = -2;

  /// The places a tie further along can go at for `drawn`, from two past its own: none if `places`
  /// hasn't room.
  static int further(BigDecimal drawn, int places) {
    return Math.max(0, places - drawn.scale() - 1);
  }

  static BigDecimal of(int kind, BigDecimal drawn, int place, DecimalDomain domain) {
    var unscaled = drawn.unscaledValue();
    int scale = drawn.scale();
    var tie =
        new BigDecimal(unscaled.multiply(BigInteger.TEN).add(BigInteger.valueOf(5)), scale + 1);
    if (kind == KINDS - 1) {
      var edge = new BigDecimal(unscaled, NEGATIVE_SCALE);
      return domain.holdsAnyScale(edge) ? edge : drawn;
    }
    var edge =
        switch (kind) {
          case 0 -> BigDecimal.ZERO.setScale(domain.places());
          case 1 -> tie;
          case 2 -> new BigDecimal(unscaled, domain.places());
          case 3 -> new BigDecimal(unscaled.multiply(BigInteger.TEN), scale + 1);
          case FURTHER -> digitsThen(drawn, scale + 2 + place, "5");
          case 5 -> digitsThen(drawn, domain.places(), "4");
          default -> tie.negate();
        };
    return domain.holds(edge) ? edge : drawn;
  }

  /// `drawn`'s digits, then zeros, then `last` at `scale`, or for a 4, the 4 at the place after
  /// `drawn`'s and 9s to `scale`: `1.2` gives `1.205` or `1.2499`. Its sign is `drawn`'s.
  private static BigDecimal digitsThen(BigDecimal drawn, int scale, String last) {
    if (scale <= drawn.scale()) {
      return drawn;
    }
    var digits = new StringBuilder(drawn.unscaledValue().abs().toString());
    if (last.equals("4")) {
      digits.append('4').append("9".repeat(scale - drawn.scale() - 1));
    } else {
      digits.append("0".repeat(scale - drawn.scale() - 1)).append(last);
    }
    var magnitude = new BigDecimal(new BigInteger(digits.toString()), scale);
    return drawn.signum() < 0 ? magnitude.negate() : magnitude;
  }
}
