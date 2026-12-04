package io.proptastic;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.function.Predicate;

/**
 * The days a date domain draws from, each by its index, earliest first: every day of its range,
 * worked out, or the days {@code .excluding} and {@code .on} leave, listed once (decision 79). A
 * draw picks an index, so no day is filtered away and no shrink leaves them.
 */
abstract sealed class AllowedDays {
  /** How many days there are. */
  abstract long count();

  /** The day at {@code index}, from 0 to {@link #count()} less 1. */
  abstract LocalDate at(long index);

  /** The index of the day nearest {@code day}, the earlier of two as near. */
  abstract long nearest(LocalDate day);

  /** Whether {@code day} is one of them. */
  abstract boolean has(LocalDate day);

  /** Every day from {@code min} to {@code max}. */
  static AllowedDays every(LocalDate min, LocalDate max) {
    return new Every(min.toEpochDay(), max.toEpochDay());
  }

  /** The days from {@code min} to {@code max} that {@code allowed} keeps; none if it keeps none. */
  static Listed listed(LocalDate min, LocalDate max, Predicate<LocalDate> allowed) {
    var days = new long[(int) (max.toEpochDay() - min.toEpochDay() + 1)];
    int kept = 0;
    for (long day = min.toEpochDay(); day <= max.toEpochDay(); day++) {
      if (allowed.test(LocalDate.ofEpochDay(day))) {
        days[kept++] = day;
      }
    }
    return new Listed(Arrays.copyOf(days, kept));
  }

  /** A range's every day, worked out from its ends: a range may hold billions. */
  private static final class Every extends AllowedDays {
    private final long first;
    private final long last;

    Every(long first, long last) {
      this.first = first;
      this.last = last;
    }

    @Override
    long count() {
      return last - first + 1;
    }

    @Override
    LocalDate at(long index) {
      return LocalDate.ofEpochDay(first + index);
    }

    @Override
    long nearest(LocalDate day) {
      return Math.max(first, Math.min(last, day.toEpochDay())) - first;
    }

    @Override
    boolean has(LocalDate day) {
      return day.toEpochDay() >= first && day.toEpochDay() <= last;
    }
  }

  /** The days a refinement left, at most 100,000, as epoch days in order. */
  static final class Listed extends AllowedDays {
    private final long[] days;

    Listed(long[] days) {
      this.days = days;
    }

    @Override
    long count() {
      return days.length;
    }

    @Override
    LocalDate at(long index) {
      return LocalDate.ofEpochDay(days[(int) index]);
    }

    @Override
    long nearest(LocalDate day) {
      int found = Arrays.binarySearch(days, day.toEpochDay());
      if (found >= 0) {
        return found;
      }
      int after = -found - 1;
      if (after == 0) {
        return 0;
      }
      if (after == days.length) {
        return days.length - 1L;
      }
      long sooner = day.toEpochDay() - days[after - 1];
      long later = days[after] - day.toEpochDay();
      return later < sooner ? after : after - 1L;
    }

    @Override
    boolean has(LocalDate day) {
      return Arrays.binarySearch(days, day.toEpochDay()) >= 0;
    }

    /** Each day, in order, as epoch days: the array itself, which nothing changes. */
    long[] epochDays() {
      return days;
    }
  }
}
