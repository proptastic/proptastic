package io.proptastic;

import static io.proptastic.Proptastic.*;
import static java.time.DayOfWeek.FRIDAY;
import static java.time.DayOfWeek.MONDAY;
import static java.time.DayOfWeek.SATURDAY;
import static java.time.DayOfWeek.SUNDAY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.Choices;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.time.LocalDate;
import java.time.Month;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * dates(): drawn by construction from the allowed days, a fifth of tries on calendar edges, and
 * shrinking toward Monday 1 January 2001 (decisions 79 and 80).
 */
class DatesTest {
  private static final LocalDate JAN_1 = LocalDate.of(2026, 1, 1);
  private static final LocalDate DEC_31 = LocalDate.of(2026, 12, 31);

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

  private static List<LocalDate> drawn(DateDomain domain, int tries) {
    var drawn = new ArrayList<LocalDate>();
    forAll(domain).tries(tries).seed(0x5eedL).check(drawn::add);
    return drawn;
  }

  /** The counterexample's line of a property that fails where {@code fails} holds. */
  private static String shrunk(DateDomain domain, Predicate<LocalDate> fails) {
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(domain)
                    .tries(2_000)
                    .seed(0x5eedL)
                    .check(day -> {
                      if (fails.test(day)) {
                        throw new AssertionError("fails on " + day);
                      }
                    }));
    return failure
        .getMessage()
        .lines()
        .filter(line -> line.contains("counterexample: "))
        .findFirst()
        .orElseThrow();
  }

  @Test
  void anUnboundedDateIsInTheWindow() {
    assertThat(drawn(dates(), 2_000))
        .allMatch(day -> !day.isBefore(LocalDate.of(1900, 1, 1)))
        .allMatch(day -> !day.isAfter(LocalDate.of(2100, 12, 31)));
  }

  @Test
  void anyFailureShrinksToTheAnchorOrTheBoundNearestIt() {
    assertThat(shrunk(dates(), day -> true)).endsWith("day = 2001-01-01");
    assertThat(shrunk(dates().atLeast(JAN_1), day -> true)).endsWith("day = 2026-01-01");
    assertThat(shrunk(dates().atMost(LocalDate.of(1999, 6, 30)), day -> true))
        .endsWith("day = 1999-06-30");
  }

  @Test
  void aLeapDayFailureShrinksToTheLeapDayNearestTheAnchor() {
    assertThat(
            shrunk(dates(), day -> day.getMonth() == Month.FEBRUARY && day.getDayOfMonth() == 29))
        .endsWith("day = 2000-02-29");
  }

  @Test
  void theCounterexamplesPinIsSource() {
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(dates())
                    .check(day -> {
                      throw new AssertionError("no");
                    }));
    assertThat(failure.getMessage()).contains(".example(LocalDate.of(2001, 1, 1))");
  }

  @Test
  void excludingLeavesOutDaysOfTheWeekNeverDrawingThem() {
    var days = drawn(dates().atLeast(JAN_1).atMost(DEC_31).excluding(SATURDAY, SUNDAY), 5_000);
    assertThat(days)
        .noneMatch(day -> day.getDayOfWeek() == SATURDAY || day.getDayOfWeek() == SUNDAY);
    assertThat(new HashSet<>(days)).hasSizeGreaterThan(200);
  }

  @Test
  void excludingTakesASetAndAPredicateAndOnKeepsOnlyItsDays() {
    var holidays = Set.of(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 25));
    var noHolidays = dates().atLeast(JAN_1).atMost(DEC_31).excluding(holidays);
    assertThat(drawn(noHolidays, 3_000)).noneMatch(holidays::contains);
    var notFirsts = dates().excluding(day -> day.getDayOfMonth() == 1);
    assertThat(drawn(notFirsts, 3_000)).noneMatch(day -> day.getDayOfMonth() == 1);
    var weekends = dates().atLeast(JAN_1).atMost(DEC_31).on(SATURDAY, SUNDAY);
    assertThat(drawn(weekends, 3_000))
        .allMatch(day -> day.getDayOfWeek() == SATURDAY || day.getDayOfWeek() == SUNDAY);
  }

  @Test
  void aRefinedFailureShrinksToTheAllowedDayNearestTheAnchor() {
    assertThat(shrunk(dates().excluding(SATURDAY, SUNDAY), day -> true))
        .endsWith("day = 2001-01-01");
    assertThat(shrunk(dates().excluding(MONDAY), day -> true)).endsWith("day = 2000-12-31");
    assertThat(shrunk(dates().on(SATURDAY), day -> true)).endsWith("day = 2000-12-30");
    assertThat(shrunk(dates().on(FRIDAY), day -> day.isAfter(LocalDate.of(2001, 6, 1))))
        .endsWith("day = 2001-06-08");
  }

  @Test
  void exhaustivelyRunsEachAllowedDayOnce() {
    var seen = new ArrayList<LocalDate>();
    forAll(dates().atLeast(JAN_1).atMost(DEC_31).excluding(SATURDAY, SUNDAY))
        .exhaustively()
        .allow("nondeterministic", "counts its checks")
        .check(seen::add);
    assertThat(seen).hasSize(261).doesNotHaveDuplicates();
    var every = Exhaustive.every(choices -> dates().drawFrom(new Source(choices)), Exhaustive.MOST);
    assertThat(every).isPresent();
    assertThat(every.orElseThrow()).hasSize(73_414);
  }

  @Test
  void datesIsOneDomainSoItsEdgesAreWorkedOutOnce() {
    // a dates() inside a flatMap once worked out the window's edges again on every draw
    assertThat(dates()).isSameAs(dates());
  }

  @Test
  void aDayInTwoPlacesOfAClassIsOneMember() {
    var day = LocalDate.of(2024, 2, 29);
    // the range's ends are the one day: a class lists it once
    assertThat(CalendarEdges.of(AllowedDays.every(day, day), DateDomain.ANCHOR))
        .isNotEmpty()
        .allSatisfy(members -> assertThat(members).containsExactly(day));
  }

  @Test
  void aClassListsItsMembersNearestTheAnchorFirst() {
    var window = AllowedDays.every(DateDomain.EARLIEST, DateDomain.LATEST);
    var quarterEnds = CalendarEdges.of(window, DateDomain.ANCHOR).get(5);
    assertThat(Arrays.copyOf(quarterEnds, 5))
        .containsExactly(
            LocalDate.of(2000, 12, 31),
            LocalDate.of(2001, 3, 31),
            LocalDate.of(2000, 9, 30),
            LocalDate.of(2001, 6, 30),
            LocalDate.of(2000, 6, 30));
    assertThat(quarterEnds).hasSize(201 * 4).doesNotHaveDuplicates();
  }

  @Test
  void aPlainDayThatIsAnEdgeIsSaidToBeOne() {
    var leapDay = LocalDate.of(2000, 2, 29);
    // a domain of its own, as dates() is shared and works its edges out once in the JVM, in
    // whichever test draws from it first
    var window = dates().atLeast(DateDomain.EARLIEST);
    var plain = window.plainChoices(leapDay);
    assertThat(plain).isNotNull();
    var choices = Choices.replay(io.proptastic.core.TypedChoices.untyped(plain));
    assertThat(window.drawFrom(new Source(choices))).isEqualTo(leapDay);
    // its first class is the days around 29 February, where it's the first member
    var asEdge = choices.drawn().asEdges();
    assertThat(asEdge).isNotNull();
    assertThat(Objects.requireNonNull(asEdge).values()).containsExactly(1L, 1L, 0L);
  }

  @Test
  void aFifthOfTriesAreCalendarEdges() {
    var days = drawn(dates(), 10_000);
    long leapDays =
        days.stream()
            .filter(day -> day.getMonth() == Month.FEBRUARY && day.getDayOfMonth() == 29)
            .count();
    long monthEnds = days.stream().filter(day -> day.getDayOfMonth() >= 29).count();
    // uniformly, about 7 leap days and 870 of the 29th to the 31st
    assertThat(leapDays).isGreaterThan(20);
    assertThat(monthEnds).isGreaterThan(1_000);
  }

  @Test
  void anEdgeIsAChoiceExhaustivelyNeverTurns() {
    var choices = Choices.replay(io.proptastic.core.TypedChoices.untyped());
    dates().drawFrom(new Source(choices));
    assertThat(choices.drawn().bound(0)).isZero();
  }

  @Test
  void aBoundPastTheWindowMovesTheOtherEnd() {
    assertThat(drawn(dates().atLeast(LocalDate.of(2200, 1, 1)), 500))
        .allMatch(day -> day.getYear() >= 2200);
    assertThat(drawn(dates().atMost(LocalDate.of(1800, 1, 1)), 500))
        .allMatch(day -> day.getYear() <= 1800);
  }

  @Test
  void anEmptyRangeATooWideOneAndNoDayLeftAreRefused() {
    assertThatThrownBy(() -> dates().atLeast(DEC_31).atMost(JAN_1))
        .hasMessageContaining(
            "dates().atLeast(LocalDate.of(2026, 12, 31)).atMost(LocalDate.of(2026, 1, 1)) has no values");
    assertThatThrownBy(() -> dates().atLeast(LocalDate.of(1700, 1, 1)).excluding(SUNDAY))
        .hasMessageContaining("its range has more than 100,000");
    assertThatThrownBy(() -> forAll(dates().on(MONDAY).excluding(MONDAY)).check(day -> {}))
        .hasMessageContaining("leaves no day to draw");
  }

  @Test
  void greaterThanAndLessThanLeaveTheirBoundOut() {
    assertThat(drawn(dates().greaterThan(JAN_1).lessThan(LocalDate.of(2026, 1, 3)), 200))
        .containsOnly(LocalDate.of(2026, 1, 2));
  }

  @Test
  void businessCalendarEdgesComeUp() {
    var weekdays = dates().atLeast(JAN_1).atMost(DEC_31).excluding(SATURDAY, SUNDAY);
    var days = drawn(weekdays, 10_000);
    long monthsEnds =
        days.stream()
            .filter(day ->
                !day.getMonth().equals(nextWeekday(day, 1).getMonth())
                    || !day.getMonth().equals(nextWeekday(day, -1).getMonth()))
            .count();
    // uniformly, 24 of 261 weekdays: about 920
    assertThat(monthsEnds).isGreaterThan(1_100);
  }

  private static LocalDate nextWeekday(LocalDate day, int step) {
    var next = day.plusDays(step);
    while (next.getDayOfWeek() == SATURDAY || next.getDayOfWeek() == SUNDAY) {
      next = next.plusDays(step);
    }
    return next;
  }

  @Test
  void onlyALeapYearAndACenturyYearHaveTheirFebruaryEndsAsEdges() {
    var days = AllowedDays.every(LocalDate.of(1898, 1, 1), LocalDate.of(1905, 12, 31));
    var leapDays = CalendarEdges.of(days, DateDomain.ANCHOR).get(1);
    assertThat(leapDays)
        .containsExactlyInAnyOrder(
            LocalDate.of(1900, 2, 28),
            LocalDate.of(1900, 3, 1),
            LocalDate.of(1904, 2, 28),
            LocalDate.of(1904, 2, 29),
            LocalDate.of(1904, 3, 1));
  }

  /** The day {@code choices} draw from {@code domain}, the rest of them 0. */
  private static LocalDate replayed(DateDomain domain, long... choices) {
    return domain.drawFrom(
        new Source(Choices.replay(io.proptastic.core.TypedChoices.untyped(choices))));
  }

  @Test
  void aRangeThatLeavesNoDayOutHasTheCalendarsEdgesAndNoBusinessOnes() {
    var year = dates().atLeast(JAN_1).atMost(DEC_31);
    var classes = CalendarEdges.of(AllowedDays.every(JAN_1, DEC_31), DateDomain.ANCHOR);
    // a choice of class past the last is the last
    for (int kind = 0; kind <= classes.size(); kind++) {
      var nearest = classes.get(Math.min(kind, classes.size() - 1))[0];
      assertThat(replayed(year, 1, kind, 0)).as("class %d", kind).isEqualTo(nearest);
    }
  }

  /**
   * The ISO week-year's seam is around the years with a week 53, and around every year only when
   * the range has none: 2020 has one, 2021 and 2022 don't.
   */
  @Test
  void theWeekYearsSeamIsAroundEveryYearOnlyWhenNoneHasAWeek53() {
    var newYear2022 = LocalDate.of(2022, 1, 2);
    var noWeek53 =
        CalendarEdges.of(
            AllowedDays.every(LocalDate.of(2021, 12, 20), LocalDate.of(2022, 1, 10)),
            DateDomain.ANCHOR);
    var with2020 =
        CalendarEdges.of(
            AllowedDays.every(LocalDate.of(2020, 12, 20), LocalDate.of(2022, 1, 10)),
            DateDomain.ANCHOR);
    assertThat(noWeek53).anySatisfy(members -> assertThat(members).contains(newYear2022));
    assertThat(with2020)
        .anySatisfy(members -> assertThat(members).contains(LocalDate.of(2021, 1, 2)))
        .allSatisfy(members -> assertThat(members).doesNotContain(newYear2022));
  }
}
