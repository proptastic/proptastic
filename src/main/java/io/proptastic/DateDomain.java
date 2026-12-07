package io.proptastic;

import io.proptastic.core.Plain;
import io.proptastic.core.Show;
import io.proptastic.serials.Serial;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * Calendar dates, {@code LocalDate}s: {@code dates().atLeast(LocalDate.of(2026, 1, 1))
 * .excluding(SATURDAY, SUNDAY).excluding(holidays)}. Unbounded, a date is in 1 January 1900 to 31
 * December 2100. About one try in five is a calendar edge (decision 80): a leap day, a month end,
 * the ISO week-year's seam, a quarter end, and after {@code .excluding} or {@code .on} the days a
 * business calendar turns on. A counterexample shrinks toward Monday 1 January 2001, or the allowed
 * day nearest it.
 *
 * <p>{@code .excluding} and {@code .on} are drawn by construction, never by filter (decision 79):
 * the days they allow are listed once, the first time the domain draws, and each draw picks one by
 * its index. So no try is discarded, and no shrink lands on a day left out.
 */
public final class DateDomain extends Domain<LocalDate> {
  /** What a counterexample shrinks toward: a Monday, ISO week 2001-W01-1, in no leap year. */
  static final LocalDate ANCHOR = LocalDate.of(2001, 1, 1);

  /** The window an unbounded date is drawn from: 73,414 days, which every edition can hold. */
  static final LocalDate EARLIEST = LocalDate.of(1900, 1, 1);

  static final LocalDate LATEST = LocalDate.of(2100, 12, 31);

  /** How often a date is one of its calendar edges: about one try in five. */
  static final double EDGE_SHARE = 0.2;

  /** The most days a refined domain's range spans, as {@code .exhaustively()} runs at most. */
  static final long MOST_DAYS = Exhaustive.MOST;

  /**
   * {@code dates()}, one for every caller: a domain never changes, and working out the window's
   * edges, the first time it draws, takes a millisecond that a {@code dates()} written inside a
   * {@code flatMap} or a loop would otherwise pay on every draw.
   */
  private static final DateDomain ALL = new DateDomain("dates()", null, null, List.of());

  private final String said;
  private final @Nullable LocalDate low;
  private final @Nullable LocalDate high;
  private final LocalDate min;
  private final LocalDate max;
  private final List<Leave> leaving;
  private volatile @Nullable Drawing drawing;

  /** Days a refinement leaves out, with how its shape shows it. */
  private record Leave(String shape, Predicate<LocalDate> out) {}

  /**
   * What a draw needs, worked out once: the allowed days, their edge classes, and each edge's
   * choices, its class's then its own, the first class it's in, by its epoch day: a {@code
   * LocalDate}'s hash puts a day and the same day 8 years on in one bucket, so a map of the
   * window's edges keyed by date spent most of a first draw on its collisions.
   */
  private record Drawing(
      AllowedDays days,
      List<LocalDate[]> edges,
      Map<Long, long[]> asEdges,
      Whole offsets,
      long anchor) {}

  /**
   * Dates from {@code low} to {@code high}, either the window's end where it isn't said, or, when
   * the other bound has left the window, a window's length beyond it: {@code
   * dates().atLeast(LocalDate.of(2200, 1, 1))} still draws.
   */
  private DateDomain(
      String said, @Nullable LocalDate low, @Nullable LocalDate high, List<Leave> leaving) {
    this.said = said;
    this.low = low;
    this.high = high;
    this.min =
        low != null ? low : high != null && high.isBefore(EARLIEST) ? past(high, -1) : EARLIEST;
    this.max = high != null ? high : low != null && low.isAfter(LATEST) ? past(low, 1) : LATEST;
    this.leaving = List.copyOf(leaving);
    refuseEmptyOrWide();
  }

  private void refuseEmptyOrWide() {
    if (min.isAfter(max)) {
      throw TimeBounds.empty(said, min, max);
    }
    if (!leaving.isEmpty() && ChronoUnit.DAYS.between(min, max) + 1 > MOST_DAYS) {
      throw new IllegalArgumentException(
          Plain.format(
              ("proptastic: %s lists the days it draws from, but its range has more than %,d:"
                  + " bound it within %,d days"),
              said,
              MOST_DAYS,
              MOST_DAYS));
    }
  }

  /** Every date in 1900 to 2100: see {@link Proptastic#dates()}. */
  static DateDomain all() {
    return ALL;
  }

  /** {@code day} or later. */
  public DateDomain atLeast(LocalDate day) {
    return new DateDomain(word("atLeast", day), day, high, leaving);
  }

  /** {@code day} or sooner. */
  public DateDomain atMost(LocalDate day) {
    return new DateDomain(word("atMost", day), low, day, leaving);
  }

  /** Later than {@code day}. */
  public DateDomain greaterThan(LocalDate day) {
    return new DateDomain(word("greaterThan", day), day.plusDays(1), high, leaving);
  }

  /** Sooner than {@code day}. */
  public DateDomain lessThan(LocalDate day) {
    return new DateDomain(word("lessThan", day), low, day.minusDays(1), leaving);
  }

  /** Dates on any day of the week but {@code days}: {@code .excluding(SATURDAY, SUNDAY)}. */
  public DateDomain excluding(DayOfWeek... days) {
    var out = weekdays(days);
    return leave("excluding(" + names(out) + ")", day -> out.contains(day.getDayOfWeek()));
  }

  /** Dates but {@code days}: a test's own holidays, {@code .excluding(holidays)}. */
  public DateDomain excluding(Collection<LocalDate> days) {
    var out = Set.copyOf(days);
    var shape = "excluding(dates:" + out.size() + ":" + Integer.toHexString(out.hashCode()) + ")";
    return leave(shape, out::contains);
  }

  @Override
  Domain<LocalDate> without(List<LocalDate> days) {
    return excluding(days);
  }

  /**
   * Dates but those {@code leaveOut} holds for: {@code .excluding(day -> day.getDayOfMonth() ==
   * 1)}.
   */
  public DateDomain excluding(Predicate<? super LocalDate> leaveOut) {
    Objects.requireNonNull(leaveOut);
    return leave("excluding(predicate)", leaveOut::test);
  }

  /** Only dates on {@code days} of the week: {@code .on(SATURDAY, SUNDAY)}. */
  public DateDomain on(DayOfWeek... days) {
    var kept = weekdays(days);
    return leave("on(" + names(kept) + ")", day -> !kept.contains(day.getDayOfWeek()));
  }

  /**
   * The dates drawn as serial numbers in {@code system}, the spreadsheet's {@code double}s: {@code
   * dates().inSerials(Serial.EXCEL_1900)}. Each is a date's serial, but also, about as often as one
   * calendar edge, a serial no real date gives, such as Excel 1900's 0 and fictitious 60, where the
   * range reaches them (decision 85). An unsaid lower end starts at the system's first day.
   */
  public Domain<Double> inSerials(Serial system) {
    var range = SerialDomain.range(said, new LocalDate[] {min, max}, low != null, system);
    var dates = range[0].equals(min) ? this : atLeast(range[0]);
    return new SerialDomain(dates.midnights(), system, range, false);
  }

  /** Each date at its start, as {@code map(LocalDate::atStartOfDay)} draws it, knowing its days. */
  private Domain<LocalDateTime> midnights() {
    var days = this;
    return new Domain<>() {
      @Override
      LocalDateTime drawFrom(Source source) {
        return days.drawFrom(source).atStartOfDay();
      }

      @Override
      String shape() {
        return "map(" + days.shape() + ")";
      }

      @Override
      long @Nullable [] plainChoices(LocalDateTime time) {
        return time.toLocalTime().equals(LocalTime.MIDNIGHT)
            ? days.plainChoices(time.toLocalDate())
            : null;
      }
    };
  }

  private DateDomain leave(String shape, Predicate<LocalDate> out) {
    var more = new ArrayList<>(leaving);
    more.add(new Leave(shape, out));
    return new DateDomain(said + "." + shape, low, high, more);
  }

  private static Set<DayOfWeek> weekdays(DayOfWeek... days) {
    var set = EnumSet.noneOf(DayOfWeek.class);
    for (var day : days) {
      set.add(Objects.requireNonNull(day));
    }
    return set;
  }

  private static String names(Set<DayOfWeek> days) {
    return days.stream().map(DayOfWeek::name).collect(Collectors.joining(", "));
  }

  /** {@code dates().atLeast(LocalDate.of(2026, 1, 1))}, as the person wrote it. */
  private String word(String word, LocalDate day) {
    return said + "." + word + "(" + Show.source(day).orElseThrow() + ")";
  }

  /** A window's length past {@code bound}, in {@code direction}, within what a date can be. */
  private static LocalDate past(LocalDate bound, int direction) {
    long window = ChronoUnit.DAYS.between(EARLIEST, LATEST);
    long target = bound.toEpochDay() + direction * window;
    long clamped =
        Math.max(LocalDate.MIN.toEpochDay(), Math.min(LocalDate.MAX.toEpochDay(), target));
    return LocalDate.ofEpochDay(clamped);
  }

  /** The first and last days it can draw. */
  LocalDate[] range() {
    return new LocalDate[] {min, max};
  }

  @Override
  String shape() {
    return "dates["
        + min
        + ","
        + max
        + "]"
        + leaving.stream().map(leave -> "." + leave.shape()).collect(Collectors.joining());
  }

  @Override
  LocalDate drawFrom(Source source) {
    var drawn = drawing();
    int mark = source.mark();
    if (source.edge(EDGE_SHARE)) {
      var members = drawn.edges().get((int) source.even(drawn.edges().size() - 1L));
      return edge(source, mark, members[(int) source.even(members.length - 1L)]);
    }
    var day = drawn.days().at(drawn.anchor() + drawn.offsets().evenly(source));
    source.asEdge(mark, this, day, drawn.asEdges().get(day.toEpochDay()));
    return day;
  }

  /** No edge, then the day's place among the allowed days, from the anchor's. */
  @Override
  long @Nullable [] plainChoices(LocalDate day) {
    var drawn = drawing();
    long index = drawn.days().nearest(day);
    if (!drawn.days().at(index).equals(day)) {
      return null;
    }
    var offset = drawn.offsets().indexOf(index - drawn.anchor());
    return offset == null ? null : new long[] {0, offset};
  }

  /** The allowed days and their edges, worked out the first time the domain draws. */
  private Drawing drawing() {
    var known = drawing;
    if (known == null) {
      known = worked();
      drawing = known;
    }
    return known;
  }

  private boolean allowed(LocalDate day) {
    for (var leave : leaving) {
      if (leave.out().test(day)) {
        return false;
      }
    }
    return true;
  }

  private Drawing worked() {
    var days =
        leaving.isEmpty()
            ? AllowedDays.every(min, max)
            : AllowedDays.listed(min, max, this::allowed);
    if (days.count() == 0) {
      throw new IllegalArgumentException(
          Plain.format("proptastic: %s leaves no day to draw between %s and %s", said, min, max));
    }
    long anchor = days.nearest(ANCHOR);
    var offsets = new Whole(-anchor, days.count() - 1 - anchor);
    var edges = CalendarEdges.of(days, ANCHOR);
    var asEdges = new HashMap<Long, long[]>();
    for (int kind = 0; kind < edges.size(); kind++) {
      var members = edges.get(kind);
      for (int member = 0; member < members.length; member++) {
        asEdges.putIfAbsent(members[member].toEpochDay(), new long[] {1, kind, member});
      }
    }
    return new Drawing(days, edges, Collections.unmodifiableMap(asEdges), offsets, anchor);
  }
}
