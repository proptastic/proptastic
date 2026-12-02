package deadlock;

import static io.proptastic.Proptastic.elements;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.longs;
import static io.proptastic.Proptastic.step;
import static io.proptastic.Proptastic.steps;
import static io.proptastic.Proptastic.thread;

import io.proptastic.Domain;
import io.proptastic.Steps;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class MovesAtOnceTest {
  // snippet: deadlock-steps
  /** Moves between the two books, on whichever desk is given. */
  static Steps<Books> moves(Transfers desk) {
    return steps(() -> new Books(desk))
        .step("move", books(), books(), quantities(), Books::move)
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
            thread(step("move", "London", "NewYork", 15L)),
            thread(step("move", "NewYork", "London", 15L)))
        .check();
  }
  // end snippet
}
