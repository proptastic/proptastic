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
  /** The Lean model of the desk's decision, the program {@code lake build} built. */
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

  @Test
  void theDeskFollowsTheModel() {
    forAll(reservations())
        .follows(
            trading(),
            order ->
                new ReservationDesk(order.position(), order.quantity(), order.limit())
                    .canExecute(order.held(), order.quantity()));
  }

  // end snippet

  // snippet: walkthrough-off-by-one-check
  @Test
  @Tag("failing")
  void anOffByOneDeskDoesnt() {
    forAll(reservations())
        .follows(
            trading(),
            order ->
                new OffByOneDesk(order.position(), order.quantity(), order.limit())
                    .canExecute(order.held(), order.quantity()));
  }
  // end snippet
}
