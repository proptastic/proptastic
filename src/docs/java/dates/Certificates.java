package dates;

import java.time.LocalDate;

/** A certificate's expiry, as the 2012 code worked it out, and as java.time does. */
final class Certificates {
  private Certificates() {}

  // snippet: valid-to
  /** A year after it's issued: the same day and month, a year on. */
  static LocalDate validTo(LocalDate issued) {
    var nextYear = issued.getYear() + 1;
    return LocalDate.of(nextYear, issued.getMonth(), issued.getDayOfMonth());
  }

  // end snippet

  static LocalDate validToFixed(LocalDate issued) {
    return issued.plusYears(1);
  }
}
