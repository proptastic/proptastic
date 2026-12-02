package deadlock;

import io.proptastic.StepBuilder;

// snippet: deadlock-booking
/** What the desk's callers do to the books: one step, a move. */
@StepBuilder
interface Booking {
  void move(String from, String to, long quantity);
}
// end snippet
