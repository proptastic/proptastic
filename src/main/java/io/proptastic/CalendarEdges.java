package io.proptastic;

import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.time.YearMonth;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/**
 * A date domain's edges as rules, not fixed dates (decision 80): each class's members within the
 * domain's days, nearest the anchor first, a class with none left out. The classes, in order: the
 * range's ends; the days around 29 February; a leap year's 366th day; the 29th to the 31st of a
 * month; the ISO week-year's seam; quarter ends; where 32-bit seconds turn, then where GPS's and
 * NTP's counters roll over; and, after {@code .excluding} or {@code .on}, each month's first and
 * last allowed days, the days either side of a run of left-out days, and those whose next day or
 * the day after is left out or in the next month.
 */
final class CalendarEdges {
  private CalendarEdges() {}

  /** How many years around the anchor classes 2 to 7 look in, so a huge range stays quick. */
  static final int YEARS = 401;

  /** Where 32-bit seconds turn: the epoch, and 2038-01-19T03:14:08Z. */
  private static final List<LocalDate> SECONDS_TURN =
      List.of(
          LocalDate.of(1969, 12, 31),
          LocalDate.of(1970, 1, 1),
          LocalDate.of(2038, 1, 19),
          LocalDate.of(2038, 1, 20));

  /**
   * The counters that rolled over, or will, after those four in class 7: GPS's week number either
   * side of 1999's and 2019's rollovers, NTP's seconds running out in 2036, and GPS's third
   * rollover (decision 161).
   */
  private static final List<LocalDate> ROLLOVERS =
      List.of(
          LocalDate.of(1999, 8, 21),
          LocalDate.of(1999, 8, 22),
          LocalDate.of(2019, 4, 6),
          LocalDate.of(2019, 4, 7),
          LocalDate.of(2036, 2, 7),
          LocalDate.of(2038, 11, 20),
          LocalDate.of(2038, 11, 21));

  /** Each class that has a member among {@code days}, its members nearest {@code anchor} first. */
  static List<LocalDate[]> of(AllowedDays days, LocalDate anchor) {
    var near = days.at(days.nearest(anchor));
    var years = years(days, near.getYear());
    var classes = new ArrayList<Collection<LocalDate>>();
    classes.add(set(days, add -> ends(days, add)));
    classes.add(set(days, add -> years.forEach(year -> leapDays(year, add))));
    classes.add(set(days, add -> years.forEach(year -> leapYearEnd(year, add))));
    classes.add(set(days, add -> years.forEach(year -> monthEnds(year, add))));
    classes.add(seams(days, years));
    classes.add(set(days, add -> years.forEach(year -> quarterEnds(year, add))));
    var turns = set(days, add -> SECONDS_TURN.forEach(add));
    var rollovers = set(days, add -> ROLLOVERS.forEach(add));
    if (days instanceof AllowedDays.Listed listed) {
      classes.addAll(BusinessEdges.of(listed));
    }
    var ordered =
        classes.stream()
            .map(members -> leapDaysFirst(nearestFirst(members, anchor)))
            .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
    // class 7's rollovers come after its four, each part nearest the anchor first, so a saved
    // choice in it still decodes to the day it did (decision 161)
    ordered.add(6, then(nearestFirst(turns, anchor), nearestFirst(rollovers, anchor)));
    return ordered.stream().filter(members -> members.length > 0).toList();
  }

  private static LocalDate[] then(LocalDate[] first, LocalDate[] second) {
    var out = Arrays.copyOf(first, first.length + second.length);
    System.arraycopy(second, 0, out, first.length, second.length);
    return out;
  }

  /** The years classes 2 to 7 look in: the range's, at most {@link #YEARS} around {@code year}. */
  private static List<Integer> years(AllowedDays days, int year) {
    int first = Math.max(days.at(0).getYear(), year - YEARS / 2);
    int last = Math.min(days.at(days.count() - 1).getYear(), year + YEARS / 2);
    var years = new ArrayList<Integer>();
    for (int each = first; each <= last; each++) {
      years.add(each);
    }
    return years;
  }

  /**
   * What {@code adding} adds, kept only where it's one of {@code days}, a day added twice twice:
   * {@link #nearestFirst} drops the repeats, as it sorts them anyway.
   */
  private static List<LocalDate> set(AllowedDays days, Consumer<Consumer<LocalDate>> adding) {
    var members = new ArrayList<LocalDate>();
    adding.accept(
        day -> {
          if (days.has(day)) {
            members.add(day);
          }
        });
    return members;
  }

  private static void ends(AllowedDays days, Consumer<LocalDate> add) {
    add.accept(days.at(0));
    add.accept(days.at(days.count() - 1));
  }

  /**
   * A leap year's 29 February and the days either side, and a century year's 28 February and 1
   * March where it isn't leap, as 1900 and 2100 aren't: the years a leap-year rule gets wrong.
   */
  private static void leapDays(int year, Consumer<LocalDate> add) {
    boolean leap = LocalDate.of(year, 1, 1).isLeapYear();
    if (!leap && year % 100 != 0) {
      return;
    }
    add.accept(LocalDate.of(year, 2, 28));
    if (leap) {
      add.accept(LocalDate.of(year, 2, 29));
    }
    add.accept(LocalDate.of(year, 3, 1));
  }

  private static void leapYearEnd(int year, Consumer<LocalDate> add) {
    if (LocalDate.of(year, 1, 1).isLeapYear()) {
      add.accept(LocalDate.of(year, 12, 31));
    }
  }

  private static void monthEnds(int year, Consumer<LocalDate> add) {
    for (var month : Month.values()) {
      var length = YearMonth.of(year, month).lengthOfMonth();
      for (int day = 29; day <= length; day++) {
        add.accept(LocalDate.of(year, month, day));
      }
    }
  }

  private static void quarterEnds(int year, Consumer<LocalDate> add) {
    for (int month = 3; month <= 12; month += 3) {
      add.accept(YearMonth.of(year, month).atEndOfMonth());
    }
  }

  /**
   * 28 December to 4 January around each year with an ISO week 53, where 1 January can be in the
   * year before's last week; around every year if none has one.
   */
  private static List<LocalDate> seams(AllowedDays days, List<Integer> years) {
    var long53 =
        set(
            days,
            add ->
                years.stream().filter(CalendarEdges::hasWeek53).forEach(year -> seam(year, add)));
    return long53.isEmpty() ? set(days, add -> years.forEach(year -> seam(year, add))) : long53;
  }

  private static boolean hasWeek53(int year) {
    return LocalDate.of(year, 12, 28).get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) == 53;
  }

  private static void seam(int year, Consumer<LocalDate> add) {
    if (year == Year.MAX_VALUE) {
      return; // no 1 January after it
    }
    var start = LocalDate.of(year, 12, 28);
    for (int day = 0; day < 8; day++) {
      add.accept(start.plusDays(day));
    }
  }

  /**
   * The members with any 29 February first, each part still nearest the anchor first: a failure
   * that only leap days cause shrinks by lowering the member, and every member below a leap day is
   * then one too, so it reaches the leap day nearest the anchor.
   */
  private static LocalDate[] leapDaysFirst(LocalDate[] members) {
    return Arrays.stream(members)
        .sorted(Comparator.comparing((LocalDate day) -> !isLeapDay(day)))
        .toArray(LocalDate[]::new);
  }

  private static boolean isLeapDay(LocalDate day) {
    return day.getMonth() == Month.FEBRUARY && day.getDayOfMonth() == 29;
  }

  /** Each member once, nearest {@code anchor} first, the sooner of two as near. */
  private static LocalDate[] nearestFirst(Collection<LocalDate> members, LocalDate anchor) {
    long from = anchor.toEpochDay();
    var sorted =
        members.stream()
            .sorted(
                Comparator.comparingLong((LocalDate day) -> Math.abs(day.toEpochDay() - from))
                    .thenComparing(Comparator.naturalOrder()))
            .toArray(LocalDate[]::new);
    // a day added twice sorts beside itself
    int kept = 0;
    for (var day : sorted) {
      if (kept == 0 || !sorted[kept - 1].equals(day)) {
        sorted[kept++] = day;
      }
    }
    return Arrays.copyOf(sorted, kept);
  }
}
