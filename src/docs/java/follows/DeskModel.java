package follows;

import io.proptastic.core.Json;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;

// snippet: follows-model
/**
 * The model of the desk's decision, as a program: its first line names it and its outcomes, then
 * for each line of values in, an order, it says the outcome and the answer the code should give.
 */
final class DeskModel {
  public static void main(String[] arguments) throws Exception {
    System.out.println(
        "{\"model\":\"Desk.canExecute\",\"outcomes\":["
            + "{\"name\":\"fits\",\"about\":\"the order fits within the limit\"},"
            + "{\"name\":\"breach\",\"about\":\"the order would breach the limit\"}]}");
    var in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
    for (var line = in.readLine(); line != null; line = in.readLine()) {
      var order = (Map<?, ?>) ((List<?>) Objects.requireNonNull(Json.read(line))).get(0);
      long held = number(order, "held");
      long quantity = number(order, "quantity");
      long limit = number(order, "limit");
      boolean fits = held + quantity <= limit;
      System.out.println(
          "{\"outcome\":\"%s\",\"answer\":%s}".formatted(fits ? "fits" : "breach", fits));
    }
  }

  private static long number(Map<?, ?> order, String name) {
    return (Long) Objects.requireNonNull(order.get(name), name);
  }
}
// end snippet
