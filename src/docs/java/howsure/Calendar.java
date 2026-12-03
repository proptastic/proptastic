package howsure;

// snippet: how-sure-calendar
/** Which years have a 29 February. */
final class Calendar {
  /** Every fourth year is a leap year, but a century isn't. */
  static boolean isLeap(int year) {
    return year % 4 == 0 && year % 100 != 0;
  }
}
// end snippet
