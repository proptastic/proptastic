package patterns;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoField;
import java.util.Locale;

/** docs/patterns/round-trip.mdx: a time and a date written as text and read back. */
final class Stamps {
  private Stamps() {}

  // snippet: stamps
  private static final DateTimeFormatter TIME =
      new DateTimeFormatterBuilder()
          .appendPattern("hh:mm")
          .parseDefaulting(ChronoField.AMPM_OF_DAY, 0)
          .toFormatter(Locale.ROOT);

  static String time(LocalTime time) {
    return TIME.format(time);
  }

  static LocalTime readTime(String text) {
    return LocalTime.parse(text, TIME);
  }

  @SuppressWarnings("MisusedWeekYear") // the bug this page finds
  static String date(LocalDate date) {
    return date.format(DateTimeFormatter.ofPattern("YYYY-MM-dd", Locale.US));
  }

  static LocalDate readDate(String text) {
    return LocalDate.parse(text, DateTimeFormatter.ISO_LOCAL_DATE);
  }

  // end snippet
}
