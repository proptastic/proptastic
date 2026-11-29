package patterns;

import java.math.BigDecimal;

/** Amounts of money as people write them: 12.34 for 1234 cents. */
final class Money {
  private Money() {}

  // snippet: money
  static String format(int cents) {
    return cents / 100 + "." + cents % 100;
  }

  static int parse(String text) {
    return new BigDecimal(text).movePointRight(2).intValueExact();
  }

  // end snippet
}
