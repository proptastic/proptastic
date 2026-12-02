package walkthrough;

import static io.proptastic.Proptastic.domain;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.lean;
import static io.proptastic.Proptastic.longs;

import io.proptastic.Domain;
import io.proptastic.Model;
import io.proptastic.Property1;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import spec.ReservationDesk;

class ReserveFollowsTheModelTest {
  // snippet: walkthrough-follows-lean
  /**
   * The Lean model of the desk's decision, the program
   * {@code lake build} built.
   */
  static Model trading() {
    return lean(Path.of("src/docs/lean"), "trading-model");
  }

  /**
   * Reservations whose limit is drawn beside what they'd hold, so an
   * order that exactly fills it comes up often: drawn apart, four numbers
   * seldom meet there.
   */
  static Domain<Reservation> reservations() {
    return domain(
        longs().atLeast(0).atMost(200),
        longs().atLeast(0).atMost(100),
        longs().atLeast(1).atMost(100),
        longs().atLeast(-3).atMost(3),
        (position, reserved, quantity, slack) -> {
          var limit = Math.max(0, position + reserved + quantity + slack);
          return new Reservation(position, reserved, quantity, limit);
        });
  }

  @Test
  void theDeskFollowsTheModel() {
    forAll(reservations()).follows(trading(), approvedBy(ReservationDesk::new));
  }

  /**
   * The code's answer for an order: whether a desk, the design's or one
   * with a bug, approves it.
   */
  static Property1.Answer<Reservation> approvedBy(Desks desks) {
    return order -> {
      var desk = desks.open(order.position(), order.quantity(), order.limit());
      return desk.canExecute(order.held(), order.quantity());
    };
  }

  /** How a test opens a desk: its constructor. */
  @FunctionalInterface
  interface Desks extends java.io.Serializable {
    ReservationDesk open(long start, long quantity, long limit);
  }

  // end snippet

  // snippet: walkthrough-off-by-one-check
  @Test
  @Tag("failing")
  void anOffByOneDeskDoesnt() {
    forAll(reservations()).follows(trading(), approvedBy(OffByOneDesk::new));
  }
  // end snippet
}
