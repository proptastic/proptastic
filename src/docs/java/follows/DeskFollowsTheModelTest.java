package follows;

import static io.proptastic.Proptastic.command;
import static io.proptastic.Proptastic.domain;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.longs;

import io.proptastic.Domain;
import io.proptastic.Model;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class DeskFollowsTheModelTest {
  /** The model, started with this build's own Java: a Lean model is {@code lean(…)} instead. */
  static Model deskModel() {
    var java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    return command(java, "-cp", System.getProperty("java.class.path"), DeskModel.class.getName());
  }

  // snippet: follows-check
  /** Orders whose limit is near what they'd hold, so an order that exactly fills it comes up. */
  static Domain<Order> orders() {
    return domain(
        longs().atLeast(0).atMost(100),
        longs().atLeast(1).atMost(20),
        longs().atLeast(-2).atMost(2),
        (held, quantity, slack) -> new Order(held, quantity, held + quantity + slack));
  }

  @Test
  @Tag("failing")
  void theDeskFollowsTheModel() {
    forAll(orders())
        .follows(
            deskModel(), order -> Desk.canExecute(order.held(), order.quantity(), order.limit()));
  }
  // end snippet
}
