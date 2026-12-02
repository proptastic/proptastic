package follows;

import static io.proptastic.Proptastic.command;

import io.proptastic.Model;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

// snippet: follows-model
/**
 * The model of the desk's decision: a program that says, for each
 * order, whether it fits. A property follows it through
 * {@link #process()}, which runs this class's {@code main} as a
 * process of its own.
 */
final class DeskModel {
  /**
   * The cases the model tells apart, each with what it means and the
   * answer the code should give.
   */
  enum Outcome {
    FITS("the order fits within the limit", true),
    BREACH("the order would breach the limit", false);

    final String about;
    final boolean approved;

    Outcome(String about, boolean approved) {
      this.about = about;
      this.approved = approved;
    }

    String label() {
      return name().toLowerCase(Locale.ROOT);
    }

    /** The model's answer, as a line of the protocol. */
    String json() {
      return "{\"outcome\":\"%s\",\"answer\":%s}".formatted(label(), approved);
    }
  }

  /** The decision, written to be obviously right. */
  static Outcome decide(Order order) {
    var fits = order.held() + order.quantity() <= order.limit();
    return fits ? Outcome.FITS : Outcome.BREACH;
  }

  /**
   * This class, run as its own process with this build's Java: what
   * {@code .follows} asks.
   */
  static Model process() {
    var java = Path.of(System.getProperty("java.home"), "bin", "java");
    var classPath = System.getProperty("java.class.path");
    var main = DeskModel.class.getName();
    return command(java.toString(), "-cp", classPath, main);
  }

  /** First the model's name and outcomes, then one answer for each order in. */
  public static void main(String[] arguments) throws IOException {
    System.out.println(
        """
        {"model":"Desk.canExecute","outcomes":[\
        {"name":"fits","about":"%s"},{"name":"breach","about":"%s"}]}"""
            .formatted(Outcome.FITS.about, Outcome.BREACH.about));
    var stdin = new InputStreamReader(System.in, StandardCharsets.UTF_8);
    var in = new BufferedReader(stdin);
    for (var line = in.readLine(); line != null; line = in.readLine()) {
      var outcome = decide(order(line));
      System.out.println(outcome.json());
    }
  }

  // end snippet

  private static final Pattern NUMBER = Pattern.compile("\"(?<name>\\w+)\":(?<value>-?\\d+)");

  /** The order in a line of draws, {@code [{"held":0,"quantity":1,"limit":1}]}. */
  private static Order order(String line) {
    var numbers = new HashMap<String, Long>();
    var found = NUMBER.matcher(line);
    while (found.find()) {
      numbers.put(found.group("name"), Long.parseLong(found.group("value")));
    }
    return new Order(
        number(numbers, "held"), number(numbers, "quantity"), number(numbers, "limit"));
  }

  private static long number(Map<String, Long> numbers, String name) {
    return Objects.requireNonNull(numbers.get(name), name);
  }
}
