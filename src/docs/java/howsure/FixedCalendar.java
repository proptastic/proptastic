package howsure;

/** {@link Calendar} with its rule whole. */
final class FixedCalendar {
  private FixedCalendar() {}

  // snippet: how-sure-fixed
  /** Every fourth year, but not a century, unless it's every 400th. */
  static boolean isLeap(int year) {
    return year % 4 == 0 && (year % 100 != 0 || year % 400 == 0);
  }
  // end snippet
}
