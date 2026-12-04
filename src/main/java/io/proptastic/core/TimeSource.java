package io.proptastic.core;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Optional;

/**
 * Dates and times as Java source, so a pin line holding one compiles where it's pasted: {@code
 * LocalDate.of(2000, 2, 29)}, not the {@code 2000-02-29} a person reads, which is ISO 8601, each
 * type's own {@code toString}.
 */
final class TimeSource {
  private TimeSource() {}

  /**
   * A date or a time as a person reads it, ISO 8601's {@code 2000-02-29}, or a UUID as its text:
   * none for the rest.
   */
  static Optional<String> plain(Object value) {
    return isTime(value) ? Optional.of(value.toString()) : Optional.empty();
  }

  private static boolean isTime(Object value) {
    return value instanceof LocalDate
        || value instanceof LocalTime
        || value instanceof LocalDateTime
        || value instanceof Instant
        || value instanceof Duration
        || value instanceof ZoneId
        || value instanceof ZonedDateTime
        || value instanceof java.util.UUID;
  }

  static Optional<String> of(Object value) {
    if (value instanceof LocalDate date) {
      return Optional.of(date(date));
    }
    if (value instanceof LocalTime time) {
      return Optional.of("LocalTime.of(" + time(time) + ")");
    }
    if (value instanceof LocalDateTime dateTime) {
      return Optional.of(dateTime(dateTime));
    }
    if (value instanceof ZonedDateTime zoned) {
      var of =
          "ZonedDateTime.of(%s, %s)"
              .formatted(dateTime(zoned.toLocalDateTime()), zone(zoned.getZone()));
      // ZonedDateTime.of takes the earlier offset of a wall time the zone repeats
      boolean later = !zoned.equals(zoned.withEarlierOffsetAtOverlap());
      return Optional.of(later ? of + ".withLaterOffsetAtOverlap()" : of);
    }
    return parsed(value);
  }

  /** The types whose ISO text is their source's argument: an instant, a length, a zone. */
  private static Optional<String> parsed(Object value) {
    if (value instanceof Instant instant) {
      return Optional.of("Instant.parse(" + Show.quoted(instant.toString()) + ")");
    }
    if (value instanceof Duration length) {
      return Optional.of("Duration.parse(" + Show.quoted(length.toString()) + ")");
    }
    if (value instanceof ZoneId zone) {
      return Optional.of(zone(zone));
    }
    return Optional.empty();
  }

  private static String zone(ZoneId zone) {
    return zone instanceof ZoneOffset offset
        ? "ZoneOffset.of(" + Show.quoted(offset.getId()) + ")"
        : "ZoneId.of(" + Show.quoted(zone.getId()) + ")";
  }

  static String date(LocalDate date) {
    return "LocalDate.of(%d, %d, %d)"
        .formatted(date.getYear(), date.getMonthValue(), date.getDayOfMonth());
  }

  private static String dateTime(LocalDateTime dateTime) {
    var date = dateTime.toLocalDate();
    return "LocalDateTime.of(%d, %d, %d, %s)"
        .formatted(
            date.getYear(),
            date.getMonthValue(),
            date.getDayOfMonth(),
            time(dateTime.toLocalTime()));
  }

  /** {@code 9, 30}, or with seconds and nanoseconds where they aren't 0: {@code of}'s arguments. */
  private static String time(LocalTime time) {
    var out = new StringBuilder().append(time.getHour()).append(", ").append(time.getMinute());
    int second = time.getSecond();
    int nano = time.getNano();
    if (second != 0 || nano != 0) {
      out.append(", ").append(second);
    }
    if (nano != 0) {
      out.append(", ").append(nano);
    }
    return out.toString();
  }
}
