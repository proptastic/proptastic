package io.proptastic;

import io.proptastic.core.Plain;
import io.proptastic.core.Show;
import java.time.Duration;
import java.time.LocalTime;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Times of day, {@code LocalTime}s: {@code times().atLeast(LocalTime.of(9, 0)).every(
 * Duration.ofMinutes(15))}. Whole seconds most tries, a fraction of a second one try in 8; a
 * counterexample shrinks toward midnight, or the bound nearest it, its fraction first (decision
 * 81).
 */
public final class TimeDomain extends Domain<LocalTime> {
  /** Nanoseconds in a day: a step must divide it. */
  static final long DAY = 86_400L * Fractional.NANOS;

  private final String said;
  private final long low;
  private final long high;
  private final @Nullable Duration step;
  private final Grid grid;

  /** How the domain draws: the grid's points, or seconds and fractions. */
  private sealed interface Grid permits OnGrid, Free {}

  private record OnGrid(long step, long first, Whole points) implements Grid {}

  private record Free(Fractional times) implements Grid {}

  TimeDomain(String said, long low, long high, @Nullable Duration step) {
    this.said = said;
    this.low = low;
    this.high = high;
    this.step = step;
    this.grid = grid(said, low, high, step);
  }

  private static Grid grid(String said, long low, long high, @Nullable Duration step) {
    if (low > high) {
      throw TimeBounds.empty(said, LocalTime.ofNanoOfDay(low), LocalTime.ofNanoOfDay(high));
    }
    if (step == null) {
      return new Free(new Fractional(Fractional.split(low), Fractional.split(high), true));
    }
    long nanos = stepNanos(said, step);
    long first = Math.floorDiv(low + nanos - 1, nanos);
    long last = Math.floorDiv(high, nanos);
    if (first > last) {
      throw new IllegalArgumentException(
          Plain.format(
              "proptastic: %s has no values: no time between its bounds is a whole %s from midnight",
              said, step));
    }
    return new OnGrid(nanos, first, new Whole(0, last - first));
  }

  /** The step in nanoseconds, refused unless it divides a day. */
  static long stepNanos(String said, Duration step) {
    long nanos = step.toNanos();
    if (nanos <= 0 || DAY % nanos != 0) {
      throw new IllegalArgumentException(
          Plain.format(
              "proptastic: %s takes a step that divides a day, so its grid is the same every day: %s doesn't",
              said, step));
    }
    return nanos;
  }

  /** Every time of day. */
  static TimeDomain all() {
    return new TimeDomain("times()", 0, DAY - 1, null);
  }

  /** {@code time} or later. */
  public TimeDomain atLeast(LocalTime time) {
    return new TimeDomain(word("atLeast", time), time.toNanoOfDay(), high, step);
  }

  /** {@code time} or sooner. */
  public TimeDomain atMost(LocalTime time) {
    return new TimeDomain(word("atMost", time), low, time.toNanoOfDay(), step);
  }

  /** Later than {@code time}. */
  public TimeDomain greaterThan(LocalTime time) {
    return new TimeDomain(word("greaterThan", time), time.toNanoOfDay() + 1, high, step);
  }

  /** Sooner than {@code time}. */
  public TimeDomain lessThan(LocalTime time) {
    return new TimeDomain(word("lessThan", time), low, time.toNanoOfDay() - 1, step);
  }

  /**
   * Only times a whole number of {@code step}s from midnight: {@code
   * .every(Duration.ofMinutes(15))}. The step must divide a day.
   */
  public TimeDomain every(Duration step) {
    Objects.requireNonNull(step);
    return new TimeDomain(
        said + ".every(" + Show.source(step).orElseThrow() + ")", low, high, step);
  }

  private String word(String word, LocalTime time) {
    return said + "." + word + "(" + Show.source(time).orElseThrow() + ")";
  }

  @Override
  String shape() {
    return "times[" + low + "," + high + "]" + (step == null ? "" : ".every(" + step + ")");
  }

  @Override
  LocalTime drawFrom(Source source) {
    return LocalTime.ofNanoOfDay(nanoOfDay(source));
  }

  /** The grid point's place, or the second and any fraction. */
  @Override
  long @Nullable [] plainChoices(LocalTime time) {
    long nano = time.toNanoOfDay();
    if (grid instanceof OnGrid points) {
      var index =
          nano % points.step() == 0
              ? points.points().indexOf(nano / points.step() - points.first())
              : null;
      return index == null ? null : new long[] {index};
    }
    return ((Free) grid).times().choicesOf(nano / Fractional.NANOS, nano % Fractional.NANOS);
  }

  /** A drawn time as its nanosecond of the day. */
  long nanoOfDay(Source source) {
    if (grid instanceof OnGrid points) {
      return (points.first() + points.points().evenly(source)) * points.step();
    }
    var drawn = ((Free) grid).times().draw(source);
    return drawn[0] * Fractional.NANOS + drawn[1];
  }
}
