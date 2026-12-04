package io.proptastic;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * The edges a business calendar adds, once {@code .excluding} or {@code .on} has left days out
 * (decision 80): each month's first and last allowed days, where a roll back keeps the month; the
 * allowed days either side of a run of left-out days; and the allowed days whose next day, or the
 * day after, is left out or in the next month, the shape of settling at T+1 or T+2.
 */
final class BusinessEdges {
  private BusinessEdges() {}

  static List<Set<LocalDate>> of(AllowedDays.Listed listed) {
    var days = listed.epochDays();
    var monthEnds = new TreeSet<LocalDate>();
    var aroundGaps = new TreeSet<LocalDate>();
    var settling = new TreeSet<LocalDate>();
    for (int at = 0; at < days.length; at++) {
      var day = LocalDate.ofEpochDay(days[at]);
      boolean firstOfMonth = at == 0 || !sameMonth(days[at - 1], day);
      boolean lastOfMonth = at == days.length - 1 || !sameMonth(days[at + 1], day);
      if (firstOfMonth || lastOfMonth) {
        monthEnds.add(day);
      }
      if (at > 0 && days[at] - days[at - 1] > 1) {
        aroundGaps.add(LocalDate.ofEpochDay(days[at - 1]));
        aroundGaps.add(day);
      }
      if (crosses(listed, day)) {
        settling.add(day);
      }
    }
    return List.of(monthEnds, aroundGaps, settling);
  }

  private static boolean sameMonth(long epochDay, LocalDate day) {
    var other = LocalDate.ofEpochDay(epochDay);
    return other.getYear() == day.getYear() && other.getMonth() == day.getMonth();
  }

  /**
   * Whether the day after {@code day}, or the one after that, is left out or in the next month: a
   * day past the range's end is neither, as nothing says what it would be.
   */
  private static boolean crosses(AllowedDays.Listed listed, LocalDate day) {
    var last = listed.at(listed.count() - 1);
    for (int ahead = 1; ahead <= 2; ahead++) {
      var next = day.plusDays(ahead);
      if (next.isAfter(last)) {
        return false;
      }
      if (!listed.has(next) || next.getMonth() != day.getMonth()) {
        return true;
      }
    }
    return false;
  }
}
