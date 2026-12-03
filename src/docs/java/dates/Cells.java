package dates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/** A spreadsheet importer's date conversion, as code under test would write it. */
final class Cells {
  private Cells() {}

  /** Which day a sheet's serial 0 is: the importer's own setting. */
  enum DateSystem {
    EXCEL_1900,
    EXCEL_1904
  }

  private static final LocalDateTime DAY_ZERO_1900 = LocalDate.of(1899, 12, 30).atStartOfDay();
  private static final LocalDateTime DAY_ZERO_1904 = LocalDate.of(1904, 1, 1).atStartOfDay();
  private static final double MILLIS_A_DAY = 86_400_000;

  static double toSerial(LocalDateTime time, DateSystem system) {
    long millis = ChronoUnit.MILLIS.between(zero(system), time);
    return millis / MILLIS_A_DAY;
  }

  static LocalDateTime fromSerial(double serial, DateSystem system) {
    return zero(system).plus(Math.round(serial * MILLIS_A_DAY), ChronoUnit.MILLIS);
  }

  private static LocalDateTime zero(DateSystem system) {
    return system == DateSystem.EXCEL_1900 ? DAY_ZERO_1900 : DAY_ZERO_1904;
  }

  // snippet: import-export
  private static final LocalDate MARCH_1900 = LocalDate.of(1900, 3, 1);

  /** The date of a 1900-system cell: Excel's serial 1 is 1 January 1900. */
  static LocalDate importDate(double serial) {
    var day = (long) Math.floor(serial);
    return day < 61
        ? LocalDate.of(1899, 12, 31).plusDays(day)
        : LocalDate.of(1899, 12, 30).plusDays(day);
  }

  /** A date's 1900-system serial, a day lower before March 1900. */
  static double exportDate(LocalDate day) {
    var zero = LocalDate.of(1899, 12, 30);
    if (day.isBefore(MARCH_1900)) {
      zero = zero.plusDays(1);
    }
    return ChronoUnit.DAYS.between(zero, day);
  }

  // end snippet
}
