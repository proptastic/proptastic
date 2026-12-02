package follows;

import static io.proptastic.Proptastic.domain;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.longs;

import io.proptastic.Domain;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class DeskFollowsTheModelTest {
  // snippet: follows-orders
  /**
   * Orders whose limit is drawn near what they'd hold, so one that
   * exactly fills it comes up.
   */
  static Domain<Order> orders() {
    return domain(
        longs().atLeast(0).atMost(100),
        longs().atLeast(1).atMost(20),
        longs().atLeast(-2).atMost(2),
        (held, quantity, slack) -> {
          var limit = held + quantity + slack;
          return new Order(held, quantity, limit);
        });
  }

  // end snippet

  // snippet: follows-check
  @Test
  @Tag("failing")
  void theDeskFollowsTheModel() {
    var model = DeskModel.process();
    forAll(orders()).follows(model, DeskFollowsTheModelTest::approves);
  }

  /** What the desk says of an order: the answer the model is asked for. */
  static boolean approves(Order order) {
    return Desk.canExecute(order.held(), order.quantity(), order.limit());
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
        .follows(DeskModel.process(), DeskFollowsTheModelTest::approves);
  }
  // end snippet
}
