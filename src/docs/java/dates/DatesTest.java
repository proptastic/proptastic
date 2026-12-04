package dates;

import static dates.Cells.DateSystem.EXCEL_1900;
import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.*;
import static java.time.DayOfWeek.SATURDAY;
import static java.time.DayOfWeek.SUNDAY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dates.Cells.DateSystem;
import io.proptastic.DateDomain;
import io.proptastic.Domain;
import io.proptastic.serials.Serial;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/guides/dates.mdx: the leap day, business days, settlement, a clock and serials. */
class DatesTest {
  // snippet: holidays
  /** The desk's holidays in 2025: a fixed past year, which can't go stale. */
  static final Set<LocalDate> HOLIDAYS_2025 =
      Set.of(
          LocalDate.of(2025, 1, 1),
          LocalDate.of(2025, 1, 20),
          LocalDate.of(2025, 2, 17),
          LocalDate.of(2025, 5, 26),
          LocalDate.of(2025, 6, 19),
          LocalDate.of(2025, 7, 4),
          LocalDate.of(2025, 9, 1),
          LocalDate.of(2025, 10, 13),
          LocalDate.of(2025, 11, 11),
          LocalDate.of(2025, 11, 27),
          LocalDate.of(2025, 12, 25));

  static final BusinessCalendar DESK =
      new BusinessCalendar(Set.of(SATURDAY, SUNDAY), HOLIDAYS_2025);

  // end snippet

  // snippet: days-in-2025
  static DateDomain daysIn2025() {
    var first = LocalDate.of(2025, 1, 1);
    var last = LocalDate.of(2025, 12, 31);
    return dates().atLeast(first).atMost(last);
  }

  static DateDomain businessDays() {
    return daysIn2025().excluding(SATURDAY, SUNDAY).excluding(HOLIDAYS_2025);
  }

  // end snippet

  @Tag("failing")
  // snippet: a-year-on
  @Test
  void aCertificateIsValidForAYear() {
    forAll(dates())
        .tries(1_000)
        .check(
            issued -> {
              var expires = Certificates.validTo(issued);
              assertEquals(issued.plusYears(1), expires);
            });
  }

  // end snippet

  @Test
  void theFixIsPlusYears() {
    forAll(dates())
        .check(
            issued -> {
              var expires = Certificates.validToFixed(issued);
              assertEquals(issued.plusYears(1), expires);
            });
  }

  @Tag("failing")
  // snippet: plus-months
  @Test
  void aMonthOnAndBackIsTheSameDay() {
    forAll(dates())
        .check(
            day -> {
              var back = day.plusMonths(1).minusMonths(1);
              assertEquals(day, back);
            });
  }

  // end snippet

  // snippet: adjusting
  @Test
  void anAdjustedDayIsABusinessDayInItsMonth() {
    forAll(daysIn2025())
        .check(
            day -> {
              var adjusted = DESK.modifiedFollowing(day);

              assertTrue(DESK.isBusinessDay(adjusted));
              assertEquals(day.getMonth(), adjusted.getMonth());
              assertEquals(adjusted, DESK.modifiedFollowing(adjusted));
            });
  }

  // end snippet

  // snippet: counting
  @Test
  void countingAndSteppingAgree() {
    forAll(businessDays(), integers().atLeast(-20).atMost(20))
        .check(
            (day, steps) -> {
              var later = DESK.plusBusinessDays(day, steps);

              assertEquals(steps, DESK.businessDaysBetween(day, later));
              assertEquals(-steps, DESK.businessDaysBetween(later, day));
            });
  }

  @Test
  void steppingFurtherNeverLandsSooner() {
    var steps = integers().atLeast(0).atMost(20);
    forAll(businessDays(), steps, steps)
        .check(
            (day, some, more) -> {
              var sooner = DESK.plusBusinessDays(day, some);
              var later = DESK.plusBusinessDays(day, some + more);

              assertThat(later).isAfterOrEqualTo(sooner);
            });
  }

  // end snippet

  @Tag("failing")
  // snippet: there-and-back
  @Test
  void steppingThereAndBackReturns() {
    var weekends = daysIn2025().on(SATURDAY, SUNDAY);
    forAll(weekends, integers().atLeast(1).atMost(5))
        .check(
            (day, steps) -> {
              var there = DESK.plusBusinessDays(day, steps);
              assertEquals(day, DESK.plusBusinessDays(there, -steps));
            });
  }

  // end snippet

  // snippet: settlement
  static LocalDate settle(LocalDate trade) {
    return DESK.plusBusinessDays(trade, 1);
  }

  @Test
  void aTradeSettlesOnTheNextBusinessDay() {
    forAll(businessDays().atLeast(LocalDate.of(2025, 5, 28)))
        .check(
            trade -> {
              var settles = settle(trade);

              assertTrue(DESK.isBusinessDay(settles));
              assertEquals(1, DESK.businessDaysBetween(trade, settles));
            });
  }

  // end snippet

  // snippet: stopwatch
  /** Times a run by adding up the clock's ticks. */
  static Duration elapsed(List<Duration> ticks) {
    var now = Duration.ZERO;
    for (var tick : ticks) {
      now = now.plus(tick);
    }
    return now;
  }

  // end snippet

  @Tag("failing")
  // snippet: clock-backwards
  @Test
  void aRunNeverTakesLessThanNothing() {
    var second = Duration.ofSeconds(1);
    var ticks = durations().atLeast(second.negated()).atMost(second);
    forAll(lists(ticks).ofSize(atMost(10)))
        .check(
            readings -> {
              var took = elapsed(readings);
              assertThat(took).isGreaterThanOrEqualTo(Duration.ZERO);
            });
  }

  // end snippet

  // snippet: an-hour-later
  /** The reminder for a meeting: an hour after it starts, on the wall clock. */
  static ZonedDateTime anHourLater(ZonedDateTime start) {
    var wall = start.toLocalDateTime().plusHours(1);
    return wall.atZone(start.getZone());
  }

  // end snippet

  @Tag("failing")
  // snippet: an-hour-later-test
  @Test
  void aReminderComesAnHourAfterTheStart() {
    forAll(dateTimes().inZones(zones()))
        .check(
            start -> {
              var waited = Duration.between(start, anHourLater(start));
              assertThat(waited).isEqualTo(Duration.ofHours(1));
            });
  }

  // end snippet

  // snippet: serial-round-trip
  static Domain<LocalDateTime> toTheMillisecond() {
    var first = LocalDateTime.of(1904, 1, 1, 0, 0);
    return dateTimes().atLeast(first).every(Duration.ofMillis(1));
  }

  @Test
  void aCellsDateRoundTrips() {
    forAll(toTheMillisecond(), elements(DateSystem.values()))
        .check(
            (time, system) -> {
              var serial = Cells.toSerial(time, system);
              assertEquals(time, Cells.fromSerial(serial, system));
            });
  }

  // end snippet

  @Tag("failing")
  // snippet: serial-nanoseconds
  @Test
  void aCellsDateRoundTripsToTheNanosecond() {
    forAll(dateTimes().atLeast(LocalDateTime.of(1904, 1, 1, 0, 0)))
        .check(
            time -> {
              var serial = Cells.toSerial(time, EXCEL_1900);
              assertEquals(time, Cells.fromSerial(serial, EXCEL_1900));
            });
  }

  // end snippet

  @Tag("failing")
  // snippet: importing-cells
  @Test
  void anImportedCellExportsAsItWas() {
    forAll(dates().inSerials(Serial.EXCEL_1900))
        .tries(1_000)
        .check(
            serial -> {
              var day = Cells.importDate(serial);
              assertEquals(serial, Cells.exportDate(day));
            });
  }

  // end snippet
}
