package howsure;

import static io.proptastic.Proptastic.command;

import io.proptastic.Model;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * The model of the leap-year rule, run as a process of its own, as "Follow a model" runs its desk's.
 * {@link #process()} names two outcomes, leap and common; {@link #byRule()} names the rule's four
 * cases, so a run fails unless each came up.
 */
final class LeapYearModel {
  private LeapYearModel() {}

  // snippet: how-sure-cases
  /** The rule's four cases, each with whether it's a leap year. */
  enum Case {
    COMMON("not a multiple of 4", false),
    LEAP("a multiple of 4, not of 100", true),
    CENTURY("a multiple of 100, not of 400", false),
    EVERY_400TH("a multiple of 400", true);

    final String about;
    final boolean leap;

    Case(String about, boolean leap) {
      this.about = about;
      this.leap = leap;
    }
  }

  /** Which case a year is, written as the rule is said. */
  static Case decide(int year) {
    if (year % 400 == 0) {
      return Case.EVERY_400TH;
    }
    if (year % 100 == 0) {
      return Case.CENTURY;
    }
    return year % 4 == 0 ? Case.LEAP : Case.COMMON;
  }

  // end snippet

  /** The model with two outcomes, {@code leap} and {@code common}. */
  static Model process() {
    return run("answers");
  }

  /** The model with the rule's four cases as its outcomes. */
  static Model byRule() {
    return run("cases");
  }

  private static Model run(String outcomes) {
    var java = Path.of(System.getProperty("java.home"), "bin", "java");
    var classPath = System.getProperty("java.class.path");
    var main = LeapYearModel.class.getName();
    return command(java.toString(), "-cp", classPath, main, outcomes);
  }

  /** A case's name as an outcome: {@code every-400th}. */
  static String label(Case found) {
    return found.name().toLowerCase(Locale.ROOT).replace('_', '-');
  }

  /** First the model's name and outcomes, then one answer for each year in, {@code [2000]}. */
  public static void main(String[] arguments) throws IOException {
    boolean byCase = arguments.length > 0 && arguments[0].equals("cases");
    var outcomes =
        byCase
            ? List.of(Case.values()).stream()
                .map(found -> outcome(label(found), found.about))
                .collect(Collectors.joining(","))
            : outcome("leap", "a leap year") + "," + outcome("common", "not a leap year");
    System.out.println("{\"model\":\"Calendar.isLeap\",\"outcomes\":[" + outcomes + "]}");
    var in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
    for (var line = in.readLine(); line != null; line = in.readLine()) {
      var found = decide(Integer.parseInt(line.replaceAll("[\\[\\]\\s]", "")));
      var said = byCase ? label(found) : found.leap ? "leap" : "common";
      System.out.println("{\"outcome\":\"%s\",\"answer\":%s}".formatted(said, found.leap));
    }
  }

  private static String outcome(String name, String about) {
    return "{\"name\":\"%s\",\"about\":\"%s\"}".formatted(name, about);
  }
}
