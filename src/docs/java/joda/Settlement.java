package joda;

import org.joda.time.DateTimeConstants;
import org.joda.time.LocalDate;

/** A settlement desk's code, still on Joda-Time. */
final class Settlement {
  private Settlement() {}

  // snippet: joda-settle
  /** The next business day: a day on, and past a Saturday. */
  static LocalDate settle(LocalDate trade) {
    var next = trade.plusDays(1);
    if (next.getDayOfWeek() == DateTimeConstants.SATURDAY) {
      next = next.plusDays(1);
    }
    return next;
  }

  // end snippet
}
