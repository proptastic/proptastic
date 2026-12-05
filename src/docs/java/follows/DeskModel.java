package follows;

import static io.proptastic.Model.answer;
import static io.proptastic.Model.outcome;
import static io.proptastic.Proptastic.java;

import io.proptastic.Model;
import java.util.List;
import java.util.Map;
import java.util.Objects;

// snippet: follows-model
/**
 * The model of the desk's decision: a program that says, for each
 * order, whether it fits. A property follows it through
 * {@link #process()}, which runs this class's {@code main} as a
 * process of its own.
 */
final class DeskModel {
  /** The decision, written to be obviously right. */
  static boolean fits(Map<?, ?> order) {
    var held = number(order, "held");
    return held + number(order, "quantity") <= number(order, "limit");
  }

  /** One of the order's components, a whole number in the JSON. */
  static long number(Map<?, ?> order, String component) {
    return (Long) Objects.requireNonNull(order.get(component), component);
  }

  /** This class, run with the tests' own Java: what {@code .follows} asks. */
  static Model process() {
    return java(DeskModel.class);
  }

  /** First the model's name and outcomes, then one answer for each order in. */
  public static void main(String[] arguments) {
    var outcomes =
        List.of(
            outcome("fits", "the order fits within the limit"),
            outcome("breach", "the order would breach the limit"));
    Model.serve(
        "Desk.canExecute",
        outcomes,
        values -> {
          var fits = fits((Map<?, ?>) values.get(0));
          return answer(fits ? "fits" : "breach", fits);
        });
  }
}
// end snippet
