package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** times(), dateTimes(), instants(), durations(), offsets(), .every and .inZones (decision 81). */
class TimesTest {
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

  private static <T> List<T> drawn(Domain<T> domain, int tries) {
    var drawn = new ArrayList<T>();
    forAll(domain)
        .tries(tries)
        .seed(0x5eedL)
        .allow("nondeterministic", "counts its checks")
        .check(drawn::add);
    return drawn;
  }

  /** The failure's message, of a property that fails where {@code fails} holds. */
  private static <T> String failure(Domain<T> domain, Predicate<T> fails) {
    return assertThrows(
            PropertyFailure.class,
            () ->
                forAll(domain)
                    .tries(2_000)
                    .seed(0x5eedL)
                    .check(
                        value -> {
                          if (fails.test(value)) {
                            throw new AssertionError("fails on " + value);
                          }
                        }))
        .getMessage();
  }

  @Test
  void timesAreMostlyWholeSecondsAndShrinkTowardMidnight() {
    var times = drawn(times(), 4_000);
    long fractions =
        times.stream().filter(time -> time.toNanoOfDay() % 1_000_000_000L != 0).count();
    // 1 in 8 of plain times, and 5 of the 12 edges drawn one try in 5 (decision 146)
    assertThat(fractions).isBetween(580L, 880L);
    assertThat(failure(times(), time -> true))
        .contains("value = 00:00\n", ".example(LocalTime.of(0, 0))");
    assertThat(failure(times(), time -> time.getHour() >= 13)).contains("value = 13:00\n");
  }

  @Test
  void theFractionShrinksFirst() {
    assertThat(failure(times(), time -> time.toNanoOfDay() % 1_000_000_000L != 0))
        .contains("value = 00:00:00.000000001", ".example(LocalTime.of(0, 0, 0, 1))");
  }

  @Test
  void everyKeepsTimesOnItsGrid() {
    var quarters =
        times()
            .atLeast(LocalTime.of(9, 1))
            .atMost(LocalTime.of(17, 0))
            .every(Duration.ofMinutes(15));
    assertThat(drawn(quarters, 1_000))
        .allMatch(
            time -> time.toSecondOfDay() % 900 == 0 && time.toNanoOfDay() % 1_000_000_000L == 0)
        .allMatch(
            time -> !time.isBefore(LocalTime.of(9, 15)) && !time.isAfter(LocalTime.of(17, 0)));
    assertThat(failure(quarters, time -> true)).contains("value = 09:15\n");
    assertThatThrownBy(() -> times().every(Duration.ofMinutes(7)))
        .hasMessageContaining("takes a step that divides a day");
    var seen = new ArrayList<LocalTime>();
    forAll(times().every(Duration.ofHours(1)))
        .exhaustively()
        .allow("nondeterministic", "counts its checks")
        .check(seen::add);
    assertThat(seen).hasSize(24).doesNotHaveDuplicates();
  }

  @Test
  void dateTimesAreADateThenATimeOnIt() {
    assertThat(failure(dateTimes(), time -> true))
        .contains("value = 2001-01-01T00:00\n", ".example(LocalDateTime.of(2001, 1, 1, 0, 0))");
    var from = LocalDateTime.of(2026, 3, 1, 9, 30);
    var to = LocalDateTime.of(2026, 3, 3, 17, 0);
    var within = drawn(dateTimes().atLeast(from).atMost(to), 2_000);
    assertThat(within).allMatch(time -> !time.isBefore(from) && !time.isAfter(to));
    assertThat(within).anyMatch(time -> time.getHour() < 9);
    assertThat(failure(dateTimes().atLeast(from).atMost(to), time -> true))
        .contains("value = 2026-03-01T09:30\n");
  }

  @Test
  void aDateTimesGridStartsAtItsFirstPointAfterTheBound() {
    var late = LocalDateTime.of(2026, 3, 1, 23, 30);
    assertThat(failure(dateTimes().atLeast(late).every(Duration.ofHours(1)), time -> true))
        .contains("value = 2026-03-02T00:00\n");
  }

  @Test
  void instantsAreUtcDateTimes() {
    assertThat(failure(instants(), instant -> true))
        .contains(
            "value = 2001-01-01T00:00:00Z", ".example(Instant.parse(\"2001-01-01T00:00:00Z\"))");
    var start = Instant.parse("2030-06-01T12:00:00Z");
    assertThat(drawn(instants().greaterThan(start), 500))
        .allMatch(instant -> instant.isAfter(start));
    assertThat(drawn(instants().every(Duration.ofSeconds(1)), 500))
        .allMatch(
            instant -> instant.truncatedTo(java.time.temporal.ChronoUnit.SECONDS).equals(instant));
  }

  @Test
  void durationsAreSignedWithEdgesAndShrinkTowardZero() {
    var lengths = drawn(durations(), 5_000);
    assertThat(lengths).anyMatch(Duration::isNegative);
    assertThat(lengths).contains(Duration.ofHours(23), Duration.ofHours(-25), Duration.ofNanos(1));
    assertThat(lengths).allMatch(length -> length.abs().compareTo(Duration.ofDays(73_414)) < 0);
    assertThat(failure(durations(), length -> true))
        .contains("value = PT0S", ".example(Duration.parse(\"PT0S\"))");
    assertThat(failure(durations(), length -> length.compareTo(Duration.ofHours(2)) > 0))
        .contains("value = PT2H1S\n");
    assertThat(drawn(durations().atLeast(Duration.ofSeconds(5)).atMost(Duration.ofSeconds(6)), 500))
        .allMatch(length -> length.toSeconds() == 5 || length.equals(Duration.ofSeconds(6)));
  }

  @Test
  void offsetsAreWholeMinutesWithEdgesAndShrinkToUtc() {
    var offsets = drawn(offsets(), 3_000);
    assertThat(offsets).allMatch(offset -> offset.getTotalSeconds() % 60 == 0);
    assertThat(offsets).contains(ZoneOffset.of("+05:45"), ZoneOffset.of("-18:00"));
    assertThat(failure(offsets(), offset -> true))
        .contains("value = Z\n", ".example(ZoneOffset.of(\"Z\"))");
  }

  @Test
  void inZonesPlacesADateTimeInADrawnZone() {
    var zoned = dateTimes().atLeast(LocalDateTime.of(2026, 1, 1, 0, 0)).inZones(offsets());
    assertThat(drawn(zoned, 500)).allMatch(time -> time.getYear() >= 2026);
    assertThat(failure(zoned, time -> true))
        .contains(
            "value = 2026-01-01T00:00Z",
            ".example(ZonedDateTime.of(LocalDateTime.of(2026, 1, 1, 0, 0), ZoneOffset.of(\"Z\")))");
  }

  @Test
  void aWallTimeAZoneSkipsMovesLater() {
    var skipped = LocalDateTime.of(2026, 3, 29, 1, 30);
    var london = elements(ZoneId.of("Europe/London"));
    var zoned = dateTimes().atLeast(skipped).atMost(skipped).inZones(london);
    assertThat(drawn(zoned, 5)).allMatch(time -> time.toLocalTime().equals(LocalTime.of(2, 30)));
  }

  @Test
  void emptyRangesAreRefused() {
    assertThatThrownBy(() -> times().atLeast(LocalTime.NOON).atMost(LocalTime.MIDNIGHT))
        .hasMessageContaining("has no values");
    assertThatThrownBy(() -> durations().greaterThan(Duration.ZERO).lessThan(Duration.ofNanos(1)))
        .hasMessageContaining("has no values");
    assertThatThrownBy(
            () ->
                dateTimes()
                    .atLeast(LocalDate.of(2026, 1, 2).atStartOfDay())
                    .atMost(LocalDate.of(2026, 1, 1).atStartOfDay()))
        .hasMessageContaining("has no values");
  }
}
