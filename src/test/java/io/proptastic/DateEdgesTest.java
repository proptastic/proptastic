package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.Choices;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import io.proptastic.core.TypedChoices;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.SplittableRandom;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The edge survey's times of day, zone and rollovers (decisions 146, 153 and 161). */
class DateEdgesTest {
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

  private static <T> List<T> drawn(Domain<T> domain, int count) {
    var random = new SplittableRandom(13);
    var out = new ArrayList<T>();
    for (int at = 0; at < count; at++) {
      out.add(new Source(Choices.random(random.split())).draw(domain));
    }
    return out;
  }

  private static String failure(Domain<LocalTime> domain, Predicate<LocalTime> fails) {
    return assertThrows(
            PropertyFailure.class,
            () ->
                forAll(domain)
                    .seed(0x5eedL)
                    .check(time -> {
                      if (fails.test(time)) {
                        throw new AssertionError("fails on " + time);
                      }
                    }))
        .input();
  }

  @Test
  void timesDrawEachEdgeAboutOneTryInFive() {
    var drawn = drawn(times(), 20_000);
    assertThat(drawn).containsAll(TimeDomain.EDGES);
    long edges = drawn.stream().filter(TimeDomain.EDGES::contains).count();
    assertThat(edges).isBetween(3_600L, 4_400L);
  }

  @Test
  void aBoundOrAGridKeepsTheEdgesInsideIt() {
    assertThat(drawn(times().atLeast(LocalTime.NOON), 5_000))
        .contains(LocalTime.NOON, LocalTime.MAX, LocalTime.of(13, 0))
        .doesNotContain(LocalTime.MIDNIGHT, LocalTime.of(11, 59, 59));
    assertThat(drawn(times().every(Duration.ofHours(1)), 5_000))
        .contains(LocalTime.MIDNIGHT, LocalTime.NOON, LocalTime.of(13, 0))
        .allMatch(time -> time.getMinute() == 0 && time.getSecond() == 0 && time.getNano() == 0);
  }

  /** The time {@code choices} draw from {@code domain}: an edge flag, then which edge. */
  private static LocalTime replayed(Domain<LocalTime> domain, long... choices) {
    return new Source(Choices.replay(TypedChoices.untyped(choices))).draw(domain);
  }

  @Test
  void anEdgeIsTheFlagThenItsPlaceAmongThoseInside() {
    var hourly = times().every(Duration.ofHours(1));
    // on an hourly grid: midnight, noon and 13:00
    assertThat(replayed(hourly, 1, 0)).isEqualTo(LocalTime.MIDNIGHT);
    assertThat(replayed(hourly, 1, 1)).isEqualTo(LocalTime.NOON);
    assertThat(replayed(hourly, 1, 2)).isEqualTo(LocalTime.of(13, 0));
    // up to 12:30: the five before it
    var morning = times().atMost(LocalTime.of(12, 30));
    assertThat(replayed(morning, 1, 5)).isEqualTo(LocalTime.NOON);
    assertThat(replayed(morning, 1, 6)).isEqualTo(LocalTime.NOON);
  }

  @Test
  void eachTimeIsWhatItsPlainChoicesDraw() {
    var within = times().atLeast(LocalTime.of(1, 0)).atMost(LocalTime.of(11, 0));
    var hourly = times().every(Duration.ofHours(1));
    for (var time : List.of(LocalTime.of(1, 0), LocalTime.of(10, 30, 15))) {
      // no edge between 01:00 and 11:00, so no edge flag
      assertThat(within.plainChoices(time)).hasSize(2);
      assertThat(
              new Source(Choices.replay(TypedChoices.untyped(within.plainChoices(time))))
                  .draw(within))
          .isEqualTo(time);
    }
    var seven = LocalTime.of(7, 0);
    assertThat(
            new Source(Choices.replay(TypedChoices.untyped(hourly.plainChoices(seven))))
                .draw(hourly))
        .isEqualTo(seven);
    // off the grid, no choices draw it
    assertThat(hourly.plainChoices(LocalTime.of(7, 30))).isNull();
    assertThat(within.plainChoices(LocalTime.of(12, 0))).isNull();
  }

  @Test
  void aDateTimeIsWhatItsPlainChoicesDraw() {
    var at = java.time.LocalDateTime.of(2026, 12, 7, 12, 0);
    var domain = dateTimes();
    assertThat(
            new Source(Choices.replay(TypedChoices.untyped(domain.plainChoices(at)))).draw(domain))
        .isEqualTo(at);
  }

  @Test
  void dateTimesDrawTheirTimesWithNoEdges() {
    assertThat(drawn(dateTimes(), 5_000))
        .noneMatch(time -> time.toLocalTime().equals(LocalTime.of(23, 59, 59, 999_999_999)));
  }

  @Test
  void aWrongHourLetterFailsWithinARunAndShrinksAmongTheEdges() {
    var twelve = DateTimeFormatter.ofPattern("hh:mm:ss");
    var twentyFour = DateTimeFormatter.ofPattern("HH:mm:ss");
    // hh where HH was meant: 00:00 prints as 12:00:00
    assertThat(failure(times(), time -> !twelve.format(time).equals(twentyFour.format(time))))
        .isEqualTo("time = 00:00");
    // rounding to the millisecond, half up, that runs past midnight into the day before
    assertThat(failure(times(), time -> time.plusNanos(500_000).isBefore(time)))
        .isEqualTo("time = 23:59:59.999500");
  }

  @Test
  void saoPauloIsTheThirteenthZoneAndHasDaysWithNoMidnight() {
    assertThat(ZoneDomain.ZONES).hasSize(13).last().isEqualTo(ZoneId.of("America/Sao_Paulo"));
    var day = LocalDate.of(2001, 10, 14);
    assertThat(day.atStartOfDay(ZoneId.of("America/Sao_Paulo")).toLocalTime())
        .isEqualTo(LocalTime.of(1, 0));
    assertThat(drawn(zones(), 5_000)).contains(ZoneId.of("America/Sao_Paulo"));
  }

  @Test
  void classSevenTakesTheRolloversAfterItsFour() {
    var days = AllowedDays.every(LocalDate.of(1960, 1, 1), LocalDate.of(2050, 12, 31));
    var classes = CalendarEdges.of(days, DateDomain.ANCHOR);
    assertThat(Arrays.asList(classes.get(6)))
        .containsExactly(
            LocalDate.of(1970, 1, 1),
            LocalDate.of(1969, 12, 31),
            LocalDate.of(2038, 1, 19),
            LocalDate.of(2038, 1, 20),
            LocalDate.of(1999, 8, 22),
            LocalDate.of(1999, 8, 21),
            LocalDate.of(2019, 4, 6),
            LocalDate.of(2019, 4, 7),
            LocalDate.of(2036, 2, 7),
            LocalDate.of(2038, 11, 20),
            LocalDate.of(2038, 11, 21));
    // a range that holds only rollovers still has the class
    var gps = AllowedDays.every(LocalDate.of(2019, 1, 1), LocalDate.of(2019, 12, 31));
    assertThat(CalendarEdges.of(gps, DateDomain.ANCHOR))
        .anyMatch(members ->
            Arrays.asList(members)
                .equals(List.of(LocalDate.of(2019, 4, 6), LocalDate.of(2019, 4, 7))));
  }

  @Test
  void aGridFromAnHourPastMidnightDrawsEachPointFromItsOwnChoices() {
    var hourly = times().atLeast(LocalTime.of(1, 0)).every(Duration.ofHours(1));
    for (var time : List.of(LocalTime.of(1, 0), LocalTime.of(7, 0), LocalTime.of(23, 0))) {
      assertThat(
              new Source(Choices.replay(TypedChoices.untyped(hourly.plainChoices(time))))
                  .draw(hourly))
          .isEqualTo(time);
    }
  }

  @Test
  void aDateTimeOnADayBeforeItsRangeHasNoChoices() {
    var fromNewYear = dateTimes().atLeast(LocalDateTime.of(2026, 1, 1, 0, 0));
    assertThat(fromNewYear.plainChoices(LocalDateTime.of(2025, 6, 1, 12, 0))).isNull();
  }
}
