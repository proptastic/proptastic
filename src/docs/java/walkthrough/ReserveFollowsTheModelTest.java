package walkthrough;

import static io.proptastic.Proptastic.domain;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.lean;
import static io.proptastic.Proptastic.longs;

import io.proptastic.Domain;
import io.proptastic.Model;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import spec.ReservationDesk;

class ReserveFollowsTheModelTest {
  // snippet: walkthrough-follows-lean
  /** The Lean model of the desk's decision, as {@code lake build} built it. */
  static Model trading() {
    return lean(Path.of("src/docs/lean"), "trading-model");
  }

  /**
   * Reservations whose limit is drawn beside what they'd hold, so an order that exactly fills it
   * comes up often: drawn apart, four numbers seldom meet there.
   */
  static Domain<Reservation> reservations() {
    return domain(
        longs().atLeast(0).atMost(200),
        longs().atLeast(0).atMost(100),
        longs().atLeast(1).atMost(100),
        longs().atLeast(-3).atMost(3),
        (position, reserved, quantity, slack) ->
            new Reservation(
                position, reserved, quantity, Math.max(0, position + reserved + quantity + slack)));
  }

  /** Whether the desk approves the order, beside its position and what's reserved. */
  static boolean approves(Desks desks, Reservation order) {
    var desk = desks.open(order.position(), order.quantity(), order.limit());
    return desk.canExecute(order.position() + order.reserved(), order.quantity());
  }

  @Test
  void theDeskFollowsTheModel() {
    forAll(reservations()).follows(trading(), order -> approves(ReservationDesk::new, order));
  }

  // end snippet

  // snippet: walkthrough-off-by-one-check
  @Test
  @Tag("failing")
  void anOffByOneDeskDoesnt() {
    forAll(reservations()).follows(trading(), order -> approves(OffByOneDesk::new, order));
  }

  // end snippet

  /** How a test opens a desk: the design's, or one with a bug planted. */
  @FunctionalInterface
  interface Desks extends java.io.Serializable {
    ReservationDesk open(long start, long quantity, long limit);
  }
}
