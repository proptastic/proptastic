package deadlock;

import static deadlock.BookingStep.move;
import static io.proptastic.Proptastic.elements;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.longs;
import static io.proptastic.Proptastic.thread;

import io.proptastic.Domain;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class MovesAtOnceTest {
  // snippet: deadlock-steps
  /** Moves between the two books, on whichever desk is given. */
  static BookingSteps<Books> moves(Transfers desk) {
    return BookingSteps.steps(() -> new Books(desk))
        .move(books(), books(), quantities())
        .invariant("no book passes its limit", Books::withinLimits);
  }

  static Domain<String> books() {
    return elements("London", "NewYork");
  }

  static Domain<Long> quantities() {
    return longs().atLeast(1).atMost(20);
  }

  // end snippet

  // snippet: deadlock-threads
  @Test
  @Tag("failing")
  void theInheritedDeskNeverDeadlocks() {
    forAll(moves(new TransferDesk())).threads(2).check();
  }

  // end snippet

  // snippet: deadlock-fixed
  @Test
  void theFixNeverDeadlocks() {
    forAll(moves(new OrderedTransferDesk())).threads(2).check();
  }

  // end snippet

  // snippet: deadlock-pinned
  @Test
  void theTraceTlcFoundStaysFixed() {
    forAll(moves(new OrderedTransferDesk()))
        .threads(2)
        .example(
            thread(move("London", "NewYork", 15L)), // the trace TLC found
            thread(move("NewYork", "London", 15L)))
        .check();
  }
  // end snippet
}
