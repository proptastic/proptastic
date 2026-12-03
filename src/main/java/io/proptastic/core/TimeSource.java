package io.proptastic.core;

import java.time.LocalDate;
import java.util.Optional;

/**
 * Dates and times as Java source, so a pin line holding one compiles where it's pasted: {@code
 * LocalDate.of(2000, 2, 29)}, not the {@code 2000-02-29} a person reads.
 */
final class TimeSource {
  private TimeSource() {}

  static Optional<String> of(Object value) {
    if (value instanceof LocalDate date) {
      return Optional.of(date(date));
    }
    return Optional.empty();
  }

  /** A date or a time as a person reads it, ISO 8601's {@code 2000-02-29}: none for the rest. */
  static Optional<String> plain(Object value) {
    return value instanceof LocalDate ? Optional.of(value.toString()) : Optional.empty();
  }

  static String date(LocalDate date) {
    return "LocalDate.of(%d, %d, %d)"
        .formatted(date.getYear(), date.getMonthValue(), date.getDayOfMonth());
  }
}
