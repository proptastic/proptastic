package io.proptastic;

import io.proptastic.serials.Serial;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Dates and times as serial numbers in each {@link Serial} system (decision 85), and the serials no
 * real date gives, which {@code .inSerials} draws as edges.
 */
final class Serials {
  private Serials() {}

  /** Day 0 of OLE Automation, and of Excel 1900 from 1 March 1900 on. */
  static final LocalDate OLE_ZERO = LocalDate.of(1899, 12, 30);

  static final LocalDate EXCEL_1904_ZERO = LocalDate.of(1904, 1, 1);

  /** 1 March 1900, serial 61 in Excel 1900: the day after the 29 February that never was. */
  private static final LocalDate MARCH_1900 = LocalDate.of(1900, 3, 1);

  private static final double DAY_NANOS = 86_400e9;

  /** The first date {@code system} holds. */
  static LocalDate first(Serial system) {
    return switch (system) {
      case EXCEL_1900 -> LocalDate.of(1900, 1, 1);
      case EXCEL_1904 -> EXCEL_1904_ZERO;
      case OLE_AUTOMATION -> LocalDate.of(100, 1, 1);
    };
  }

  /** The last date every system holds: 31 December 9999, serial 2,958,465 in Excel 1900. */
  static final LocalDate LAST = LocalDate.of(9999, 12, 31);

  /** {@code date}'s whole serial in {@code system}. */
  static long day(LocalDate date, Serial system) {
    return switch (system) {
      case EXCEL_1900 ->
          ChronoUnit.DAYS.between(OLE_ZERO, date) - (date.isBefore(MARCH_1900) ? 1 : 0);
      case EXCEL_1904 -> ChronoUnit.DAYS.between(EXCEL_1904_ZERO, date);
      case OLE_AUTOMATION -> ChronoUnit.DAYS.between(OLE_ZERO, date);
    };
  }

  /**
   * {@code time}'s serial: its date's, and its time of day as a fraction of a day, after the day,
   * so a negative OLE Automation value's fraction counts forward: 06:00 on 29 December 1899 is
   * -1.25.
   */
  static double of(LocalDateTime time, Serial system) {
    long day = day(time.toLocalDate(), system);
    double fraction = time.toLocalTime().toNanoOfDay() / DAY_NANOS;
    return day < 0 ? day - fraction : day + fraction;
  }

  /**
   * The date-time whose serial in {@code system} is {@code serial}: null where none is, as for
   * Excel 1900's 0 and 60.
   */
  static @Nullable LocalDateTime at(double serial, Serial system) {
    var day = (long) (serial < 0 ? Math.ceil(serial) : Math.floor(serial));
    var date = (system == Serial.EXCEL_1904 ? EXCEL_1904_ZERO : OLE_ZERO).plusDays(day);
    if (system == Serial.EXCEL_1900 && date.isBefore(MARCH_1900)) {
      date = date.plusDays(1);
    }
    if (date.isBefore(first(system))) {
      return null; // before the system's first day, as Excel 1900's 0 is
    }
    var time = date.atStartOfDay().plusNanos(Math.round(Math.abs(serial - day) * DAY_NANOS));
    return of(time, system) == serial ? time : null;
  }

  /**
   * The serials {@code system} has that a range of dates, {@code {first, last}}, reaches but that
   * no real date in it gives, or that sit where systems meet, the first the one a failure shrinks
   * to: in Excel 1900 the fictitious 60, 0, then 59 and 61 either side, and 1,462, where 1904's 0
   * falls; in OLE Automation, -1.25 for date-times, -1, and 0.
   */
  static List<Double> edges(Serial system, LocalDate[] range, boolean times) {
    var edges = new ArrayList<Double>();
    switch (system) {
      case EXCEL_1900 -> excel1900(edges, range);
      case EXCEL_1904 -> addIfWithin(edges, 0, EXCEL_1904_ZERO, range);
      case OLE_AUTOMATION -> ole(edges, range, times);
    }
    return edges;
  }

  private static void excel1900(List<Double> edges, LocalDate[] range) {
    if (!range[0].isAfter(LocalDate.of(1900, 2, 28)) && !range[1].isBefore(MARCH_1900)) {
      edges.add(60.0); // 29 February 1900, which never was
    }
    if (!range[0].isAfter(LocalDate.of(1900, 1, 1))) {
      edges.add(0.0); // the day before serial 1, which no date is
    }
    addIfWithin(edges, 59, LocalDate.of(1900, 2, 28), range);
    addIfWithin(edges, 61, MARCH_1900, range);
    addIfWithin(edges, 1_462, EXCEL_1904_ZERO, range);
  }

  private static void ole(List<Double> edges, LocalDate[] range, boolean times) {
    var before = OLE_ZERO.minusDays(1);
    if (times) {
      addIfWithin(edges, -1.25, before, range);
    }
    addIfWithin(edges, -1, before, range);
    addIfWithin(edges, 0, OLE_ZERO, range);
  }

  private static void addIfWithin(
      List<Double> edges, double serial, LocalDate date, LocalDate[] range) {
    if (!date.isBefore(range[0]) && !date.isAfter(range[1])) {
      edges.add(serial);
    }
  }
}
