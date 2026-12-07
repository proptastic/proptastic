package io.proptastic;

import static io.proptastic.Proptastic.*;
import static io.proptastic.serials.Serial.EXCEL_1900;
import static io.proptastic.serials.Serial.EXCEL_1904;
import static io.proptastic.serials.Serial.OLE_AUTOMATION;
import static java.time.DayOfWeek.SATURDAY;
import static java.time.DayOfWeek.SUNDAY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import io.proptastic.serials.Serial;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** .inSerials(system): dates as spreadsheet serial numbers (decision 85). */
class SerialsTest {
  @BeforeEach
  void freshly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.CORPUS, "off");
  }

  @AfterEach
  void asBefore() {
    System.clearProperty(Settings.REPLAY);
    System.clearProperty(Settings.CORPUS);
  }

  private static List<Double> drawn(Domain<Double> domain, int tries) {
    var drawn = new ArrayList<Double>();
    forAll(domain).tries(tries).seed(0x5eedL).check(drawn::add);
    return drawn;
  }

  /** A converter as code under test would write it: to a serial and back, at milliseconds. */
  private static LocalDateTime fromSerial(double serial, Serial system) {
    var day = (long) Math.floor(serial);
    long millis = Math.round((serial - day) * 86_400_000);
    var zero =
        system == EXCEL_1904
            ? Serials.EXCEL_1904_ZERO.atStartOfDay()
            : Serials.OLE_ZERO.atStartOfDay();
    if (system == EXCEL_1900 && serial < 61) {
      zero = zero.plusDays(1);
    }
    return zero.plusDays(day).plus(Duration.ofMillis(millis));
  }

  /**
   * Whatever the seed: seeds 21, 30 and 64 once shrank Excel 1904 to its edge 0.0, and others Excel
   * 1900 to 60.0, as an edge's choices were fewer than the anchor's.
   */
  @Test
  void aFailureShrinksToTheAnchorsSerial() {
    for (long seed = 1; seed <= 100; seed++) {
      for (var system : List.of(EXCEL_1900, OLE_AUTOMATION)) {
        assertThat(failure(dates().inSerials(system), seed)).contains("value = 36892.0");
        assertThat(failure(dateTimes().inSerials(system), seed)).contains("value = 36892.0");
      }
      assertThat(failure(dates().inSerials(EXCEL_1904), seed)).contains("value = 35430.0");
      assertThat(failure(dateTimes().inSerials(EXCEL_1904), seed)).contains("value = 35430.0");
    }
  }

  private static String failure(Domain<Double> domain, long seed) {
    return assertThrows(
            PropertyFailure.class,
            () ->
                forAll(domain)
                    .seed(seed)
                    .check(
                        value -> {
                          throw new AssertionError("no");
                        }))
        .getMessage();
  }

  @Test
  void theFictitious60AndZeroAreEdgesInEarly1900() {
    var serials = drawn(dates().inSerials(EXCEL_1900), 5_000);
    assertThat(serials).contains(60.0, 0.0, 1_462.0);
    assertThat(serials).allMatch(serial -> serial == Math.rint(serial));
    assertThat(drawn(dates().atLeast(LocalDate.of(1900, 3, 1)).inSerials(EXCEL_1900), 3_000))
        .doesNotContain(60.0, 0.0);
  }

  @Test
  void refinementsCarryOver() {
    var weekdays = dates().atLeast(LocalDate.of(2026, 1, 1)).excluding(SATURDAY, SUNDAY);
    assertThat(drawn(weekdays.inSerials(EXCEL_1900), 2_000))
        .allMatch(
            serial ->
                fromSerial(serial, EXCEL_1900).getDayOfWeek() != SATURDAY
                    && fromSerial(serial, EXCEL_1900).getDayOfWeek() != SUNDAY);
  }

  @Test
  void anUnsaidLowerEndStartsAtTheSystemsFirstDayAndASaidOneIsHeld() {
    assertThat(drawn(dates().inSerials(EXCEL_1904), 2_000)).allMatch(serial -> serial >= 0);
    assertThatThrownBy(() -> dates().atLeast(LocalDate.of(1899, 1, 1)).inSerials(EXCEL_1900))
        .hasMessageContaining("which EXCEL_1900 holds");
  }

  @Test
  void oleAutomationsNegativeFractionsCountForward() {
    var serials =
        drawn(
            dateTimes()
                .atLeast(LocalDateTime.of(1899, 12, 1, 0, 0))
                .atMost(LocalDateTime.of(1900, 1, 31, 0, 0))
                .inSerials(OLE_AUTOMATION),
            3_000);
    assertThat(serials).contains(-1.25, -1.0, 0.0);
    assertEquals(-1.25, Serials.of(LocalDateTime.of(1899, 12, 29, 6, 0), OLE_AUTOMATION));
  }

  @Test
  void theRoundTripHoldsAtMillisecondsInBothExcelSystems() {
    forAll(
            dateTimes().atLeast(LocalDateTime.of(1904, 1, 1, 0, 0)).every(Duration.ofMillis(1)),
            elements(EXCEL_1900, EXCEL_1904))
        .check((time, system) -> assertEquals(time, fromSerial(Serials.of(time, system), system)));
  }

  @Test
  void oneMomentsSerialsDifferBy1462AndAgreeWithOleFromMarch1900() {
    forAll(dateTimes().atLeast(LocalDateTime.of(1904, 1, 1, 0, 0)))
        .check(
            time ->
                assertEquals(
                    1_462.0, Serials.of(time, EXCEL_1900) - Serials.of(time, EXCEL_1904), 1e-6));
    forAll(dates())
        .check(
            day -> {
              long excel = Serials.day(day, EXCEL_1900);
              long ole = Serials.day(day, OLE_AUTOMATION);
              assertEquals(day.isBefore(LocalDate.of(1900, 3, 1)) ? ole - 1 : ole, excel);
            });
  }

  @Test
  void theRoundTripFailsAtNanosecondsAndShrinksToOneStrayNanosecond() {
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(dateTimes().atLeast(LocalDateTime.of(1904, 1, 1, 0, 0)))
                    .check(
                        time ->
                            assertEquals(
                                time, fromSerial(Serials.of(time, EXCEL_1900), EXCEL_1900))));
    assertThat(failure.getMessage()).contains("time = 2001-01-01T00:00:00.000000001");
    assertThat(ChronoUnit.DAYS.between(LocalDate.of(1904, 1, 1), LocalDate.of(2001, 1, 1)))
        .isEqualTo(35_430);
  }

  /** Excel 1900's 0 and 60 are serials no real date gives, and nor is one before 1904's first. */
  @Test
  void aSerialBeforeASystemsFirstDayIsNoDate() {
    assertThat(Serials.at(0, EXCEL_1900)).isNull();
    assertThat(Serials.at(60, EXCEL_1900)).isNull();
    assertThat(Serials.at(1, EXCEL_1900)).isEqualTo(LocalDate.of(1900, 1, 1).atStartOfDay());
    assertThat(Serials.at(-1, EXCEL_1904)).isNull();
    assertThat(Serials.at(0, EXCEL_1904)).isEqualTo(LocalDate.of(1904, 1, 1).atStartOfDay());
  }
}
