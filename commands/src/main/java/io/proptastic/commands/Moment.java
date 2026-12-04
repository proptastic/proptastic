package io.proptastic.commands;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * A moment as the events write it, ISO-8601 in UTC, {@code 2026-12-02T21:24:13.120Z}, read into
 * milliseconds since the Unix epoch, so an event can be compared with when a command started the
 * build (decision 61) without trusting a file's time. Read as the CLI reads it: a fraction of any
 * length or none, the zone {@code Z} and nothing else.
 */
final class Moment {
  private Moment() {}

  private static final Pattern WRITTEN =
      Pattern.compile(
          "(?<year>[0-9]+)-(?<month>[0-9]+)-(?<day>[0-9]+)"
              + "T(?<hour>[0-9]+):(?<minute>[0-9]+):(?<second>[0-9]+)"
              + "(?:\\.(?<fraction>[0-9]*))?Z");

  /** {@code text}'s milliseconds since the epoch; none when it isn't a moment in UTC. */
  static Optional<Long> parse(String text) {
    var matcher = WRITTEN.matcher(text);
    if (!matcher.matches()) {
      return Optional.empty();
    }
    try {
      long hour = Long.parseLong(matcher.group("hour"));
      long minute = Long.parseLong(matcher.group("minute"));
      long second = Long.parseLong(matcher.group("second"));
      if (hour >= 24 || minute >= 60 || second >= 61) {
        return Optional.empty();
      }
      var date =
          LocalDate.of(
              Integer.parseInt(matcher.group("year")),
              Integer.parseInt(matcher.group("month")),
              Integer.parseInt(matcher.group("day")));
      long seconds = date.toEpochDay() * 86_400 + hour * 3_600 + minute * 60 + second;
      return Optional.of(seconds * 1_000 + millis(matcher.group("fraction")));
    } catch (NumberFormatException | DateTimeException e) {
      return Optional.empty();
    }
  }

  /** A fraction of a second's digits as milliseconds: {@code 5} is 500, {@code 1239} is 123. */
  private static long millis(@org.jspecify.annotations.Nullable String fraction) {
    var digits = (fraction == null ? "" : fraction) + "000";
    return Long.parseLong(digits.substring(0, 3));
  }
}
