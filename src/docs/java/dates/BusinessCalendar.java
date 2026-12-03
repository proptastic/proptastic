package dates;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Set;

/** Business days: every day but the weekend and the holidays the calendar is given. */
// snippet: business-calendar
record BusinessCalendar(Set<DayOfWeek> weekend, Set<LocalDate> holidays) {
  boolean isBusinessDay(LocalDate day) {
    return !weekend.contains(day.getDayOfWeek()) && !holidays.contains(day);
  }

  /** The day itself if it's a business day, else the next one. */
  LocalDate following(LocalDate day) {
    var next = day;
    while (!isBusinessDay(next)) {
      next = next.plusDays(1);
    }
    return next;
  }

  /** Following, unless that leaves the month: then the business day before. */
  LocalDate modifiedFollowing(LocalDate day) {
    var next = following(day);
    if (next.getMonth() == day.getMonth()) {
      return next;
    }
    var before = day.minusDays(1);
    while (!isBusinessDay(before)) {
      before = before.minusDays(1);
    }
    return before;
  }

  /** {@code days} business days after {@code day}; before it when negative. */
  LocalDate plusBusinessDays(LocalDate day, int days) {
    var step = Integer.signum(days);
    var at = day;
    for (int left = Math.abs(days); left > 0; ) {
      at = at.plusDays(step);
      if (isBusinessDay(at)) {
        left--;
      }
    }
    return at;
  }

  /** The business days in [from, to), negative when to is before from. */
  int businessDaysBetween(LocalDate from, LocalDate to) {
    if (to.isBefore(from)) {
      return -businessDaysBetween(to, from);
    }
    int count = 0;
    for (var day = from; day.isBefore(to); day = day.plusDays(1)) {
      if (isBusinessDay(day)) {
        count++;
      }
    }
    return count;
  }
}
// end snippet
