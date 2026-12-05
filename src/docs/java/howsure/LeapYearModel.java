package howsure;

import static io.proptastic.Model.answer;
import static io.proptastic.Model.outcome;
import static io.proptastic.Proptastic.java;

import io.proptastic.Model;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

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
    return java(LeapYearModel.class, outcomes);
  }

  /** A case's name as an outcome: {@code every-400th}. */
  static String label(Case found) {
    return found.name().toLowerCase(Locale.ROOT).replace('_', '-');
  }

  /** The model's outcomes, then an answer for each year in, {@code [2000]}. */
  public static void main(String[] arguments) {
    boolean byCase = arguments.length > 0 && arguments[0].equals("cases");
    var outcomes =
        byCase
            ? Stream.of(Case.values()).map(found -> outcome(label(found), found.about)).toList()
            : List.of(outcome("leap", "a leap year"), outcome("common", "not a leap year"));
    Model.serve(
        "Calendar.isLeap",
        outcomes,
        values -> {
          var found = decide(Math.toIntExact((Long) values.get(0)));
          var said = byCase ? label(found) : found.leap ? "leap" : "common";
          return answer(said, found.leap);
        });
  }
}
