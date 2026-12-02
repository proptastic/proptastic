package follows;

import static io.proptastic.Proptastic.domain;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.longs;

import io.proptastic.Domain;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class DeskFollowsTheModelTest {
  // snippet: follows-orders
  /** Orders whose limit is drawn near what they'd hold, so one that exactly fills it comes up. */
  static Domain<Order> orders() {
    return domain(
        longs().atLeast(0).atMost(100),
        longs().atLeast(1).atMost(20),
        longs().atLeast(-2).atMost(2),
        (held, quantity, slack) -> new Order(held, quantity, held + quantity + slack));
  }

  // end snippet

  // snippet: follows-check
  @Test
  @Tag("failing")
  void theDeskFollowsTheModel() {
    forAll(orders())
        .follows(
            DeskModel.process(),
            order -> Desk.canExecute(order.held(), order.quantity(), order.limit()));
  }

  // end snippet

  // snippet: follows-unreachable
  /** Orders far below their limit: none can breach it. */
  static Domain<Order> smallOrders() {
    return domain(
        longs().atLeast(0).atMost(10),
        longs().atLeast(1).atMost(10),
        (held, quantity) -> new Order(held, quantity, 1_000));
  }

  @Test
  void smallOrdersAllFit() {
    forAll(smallOrders())
        .unreachable("breach", "these orders are all far below the limit")
        .follows(
            DeskModel.process(),
            order -> Desk.canExecute(order.held(), order.quantity(), order.limit()));
  }
  // end snippet
}
