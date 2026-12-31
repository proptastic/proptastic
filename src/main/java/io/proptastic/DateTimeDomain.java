package io.proptastic;

import io.proptastic.core.Show;
import io.proptastic.serials.Serial;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/// Dates with times of day and no zone, `LocalDateTime`s: a date as `dates()` draws it, with its
/// calendar edges, then a time on that date, so a counterexample shrinks toward 2001-01-01T00:00,
/// or the bound nearest it. A bound holds the time only on the bound's own date.
public final class DateTimeDomain extends Domain<LocalDateTime> {
  private final String said;
  private final @Nullable LocalDateTime low;
  private final @Nullable LocalDateTime high;
  private final @Nullable Duration step;
  private final DateDomain dates;
  private final TimeDomain wholeDay;

  DateTimeDomain(
      String said,
      @Nullable LocalDateTime low,
      @Nullable LocalDateTime high,
      @Nullable Duration step) {
    this.said = said;
    this.step = step;
    this.wholeDay = new TimeDomain(said, 0, TimeDomain.DAY - 1, step);
    this.low =
        low == null || step == null ? low : onGridFrom(low, TimeDomain.stepNanos(said, step));
    this.high = high;
    if (this.low != null && high != null && this.low.isAfter(high)) {
      throw TimeBounds.empty(said, this.low, high);
    }
    var days = DateDomain.all();
    if (this.low != null) {
      days = days.atLeast(this.low.toLocalDate());
    }
    if (high != null) {
      days = days.atMost(high.toLocalDate());
    }
    this.dates = days;
  }

  /// The first point of the grid at or after `time`: on its date, or the next midnight.
  private static LocalDateTime onGridFrom(LocalDateTime time, long step) {
    long nanos = time.toLocalTime().toNanoOfDay();
    long first = Math.floorDiv(nanos + step - 1, step) * step;
    return first >= TimeDomain.DAY
        ? time.toLocalDate().plusDays(1).atStartOfDay()
        : time.toLocalDate().atTime(LocalTime.ofNanoOfDay(first));
  }

  /// Every date and time in the dates' window.
  static DateTimeDomain all() {
    return new DateTimeDomain("dateTimes()", null, null, null);
  }

  /// `time` or later.
  public DateTimeDomain atLeast(LocalDateTime time) {
    return new DateTimeDomain(word("atLeast", time), time, high, step);
  }

  /// `time` or sooner.
  public DateTimeDomain atMost(LocalDateTime time) {
    return new DateTimeDomain(word("atMost", time), low, time, step);
  }

  /// Later than `time`.
  public DateTimeDomain greaterThan(LocalDateTime time) {
    return new DateTimeDomain(word("greaterThan", time), time.plusNanos(1), high, step);
  }

  /// Sooner than `time`.
  public DateTimeDomain lessThan(LocalDateTime time) {
    return new DateTimeDomain(word("lessThan", time), low, time.minusNanos(1), step);
  }

  /// Only times a whole number of `step`s from midnight: `.every(Duration.ofMillis(1))`. The step
  /// must divide a day.
  public DateTimeDomain every(Duration step) {
    Objects.requireNonNull(step);
    return new DateTimeDomain(
        said + ".every(" + Show.source(step).orElseThrow() + ")", low, high, step);
  }

  /// Each date-time placed in a zone drawn from `zones`, after it: `.inZones(offsets())`, the same
  /// on every machine, or `.inZones(zones())`, whose transitions are edges. A wall time the zone
  /// skips moves later by the gap; one it repeats takes the earlier offset, or the later as a
  /// choice. Provisional: a minor release may change what's drawn.
  ///
  /// ```java
  /// forAll(dateTimes().inZones(zones()))
  ///     .check(moment -> assertEquals(moment, ZonedDateTime.parse(moment.toString())));
  /// ```
  public Domain<ZonedDateTime> inZones(Domain<? extends ZoneId> zones) {
    Objects.requireNonNull(zones);
    var range = dates.range();
    var earliest = low != null ? low : range[0].atStartOfDay();
    var latest = high != null ? high : range[1].atTime(LocalTime.MAX);
    return new ZonedDomain(this, zones, earliest, latest, step != null);
  }

  /// The date-times drawn as serial numbers in `system`, a day and its fraction:
  /// `dateTimes().inSerials(Serial.OLE_AUTOMATION)`. As [DateDomain#inSerials], with times whose
  /// fractions are edges too: 0, 0.5, a millisecond, and under half a millisecond before 1.
  public Domain<Double> inSerials(Serial system) {
    var range = SerialDomain.range(said, dates.range(), low != null, system);
    var times = range[0].equals(dates.range()[0]) ? this : atLeast(range[0].atStartOfDay());
    return new SerialDomain(times, system, range, true);
  }

  private String word(String word, LocalDateTime time) {
    return said + "." + word + "(" + Show.source(time).orElseThrow() + ")";
  }

  @Override
  String shape() {
    return "dateTimes[" + low + "," + high + "]" + (step == null ? "" : ".every(" + step + ")");
  }

  @Override
  LocalDateTime drawFrom(Source source) {
    int mark = source.mark();
    var date = dates.drawFrom(source);
    // no edge and its place: an edge's class and member say nothing of the day before
    if (source.mark() == mark + 2) {
      source.timeFollows();
    }
    return date.atTime(timesOn(date).plain(source));
  }

  /// The date's choices, then the time's on it.
  @Override
  long @Nullable [] plainChoices(LocalDateTime time) {
    var date = dates.plainChoices(time.toLocalDate());
    var onIt = timesOn(time.toLocalDate()).plainTimeChoices(time.toLocalTime());
    return date == null || onIt == null ? null : then(date, onIt);
  }

  /// The times allowed on `date`: all of them, but on a bound's own date.
  private TimeDomain timesOn(LocalDate date) {
    boolean first = low != null && date.equals(low.toLocalDate());
    boolean last = high != null && date.equals(high.toLocalDate());
    if (!first && !last) {
      return wholeDay;
    }
    long from = first ? Objects.requireNonNull(low).toLocalTime().toNanoOfDay() : 0;
    long to = last ? Objects.requireNonNull(high).toLocalTime().toNanoOfDay() : TimeDomain.DAY - 1;
    return new TimeDomain(said, from, to, step);
  }
}
