package io.proptastic;

import java.math.BigDecimal;
import java.math.BigInteger;

/**
 * A decimal domain's edges, each made from a value it drew, so it stays within the domain: zero at
 * the most places; a tie, halfway between two values at one place more, where rounding modes
 * differ; the value's digits at the most places; and the value at one place more, equal by {@code
 * compareTo} but not by {@code equals}, as {@code 1.0} and {@code 1.00} are. An edge the domain
 * can't hold is the value drawn.
 */
final class DecimalEdges {
  private DecimalEdges() {}

  static final int KINDS = 4;

  static BigDecimal of(int kind, BigDecimal drawn, DecimalDomain domain) {
    var unscaled = drawn.unscaledValue();
    int scale = drawn.scale();
    var edge =
        switch (kind) {
          case 0 -> BigDecimal.ZERO.setScale(domain.places());
          case 1 ->
              new BigDecimal(
                  unscaled.multiply(BigInteger.TEN).add(BigInteger.valueOf(5)), scale + 1);
          case 2 -> new BigDecimal(unscaled, domain.places());
          default -> new BigDecimal(unscaled.multiply(BigInteger.TEN), scale + 1);
        };
    return domain.holds(edge) ? edge : drawn;
  }
}
