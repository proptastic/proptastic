package migrating;

/** Amounts in cents, written as a price: 150 is "1.50". */
final class Money {
  private Money() {}

  // snippet: money-format
  /** 150 cents as "1.50". */
  static String format(long cents) {
    return cents / 100 + "." + cents % 100;
  }

  // end snippet

  /** "1.50" as 150 cents. */
  static long parse(String shown) {
    var parts = shown.split("\\.", -1);
    var whole = Long.parseLong(parts[0]);
    var fraction = parts[1].length() == 1 ? parts[1] + "0" : parts[1];
    return whole * 100 + Long.parseLong(fraction);
  }
}
