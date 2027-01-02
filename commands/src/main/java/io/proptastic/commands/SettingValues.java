package io.proptastic.commands;

import io.proptastic.core.Settings;
import io.proptastic.core.Token;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * The settings a property refuses when their value isn't one they take, as the contract's {@code
 * settings} says what each takes: {@code doctor} says so before a run does. A setting that takes
 * any value, or reads what it doesn't know as off, isn't here.
 */
final class SettingValues {
  private SettingValues() {}

  /** What a wrong value stops: every property, or only what reads the setting. */
  private static final String EVERY = "every property fails";

  private static final String READS = "a property that reads it fails";

  /**
   * A setting, and what its value must be.
   *
   * @param isnt what a wrong value isn't: {@code a whole number}
   * @param so what a wrong value does
   * @param example a value it takes
   */
  private record Taken(
      String name, Predicate<String> takes, String isnt, String so, String example) {}

  private static final Pattern WHOLE = Pattern.compile("[0-9]{1,9}");

  private static final List<Taken> TAKEN =
      List.of(
          new Taken("SEED", SettingValues::seed, "0x and up to 16 hex digits", EVERY, "0x5eed"),
          whole("TRIES", EVERY, "1000"),
          whole("REDRAWS", READS, "20"),
          one("PROFILE", EVERY, "local", "pr", "nightly"),
          new Taken(
              "BUDGET", SettingValues::duration, "a duration such as 500ms or 2s", EVERY, "2s"),
          new Taken(
              "CERTAINTY",
              SettingValues::certainty,
              "a chance above 0 and at most 0.05",
              READS,
              "1e-9"),
          one("INCOMPLETE", READS, "report", "fail"),
          new Taken("REPLAY", SettingValues::token, "a whole replay token", EVERY, "false"),
          whole("FUZZ_KEEP", "fuzz stops", "1000"),
          one("MODEL_UNAVAILABLE_SKIP", READS, "on", "off"),
          one("COLOR", READS, "auto", "always", "never"),
          one("NUMBERS", EVERY, "named", "decimal"));

  /** A setting whose value it doesn't take. */
  record Wrong(String variable, String value, String isnt, String so, String example) {
    String said() {
      return variable + " is " + value + ", which isn't " + isnt;
    }
  }

  /** The settings of {@code environment} whose values they don't take. */
  static List<Wrong> in(Map<String, String> environment) {
    var wrong = new ArrayList<Wrong>();
    for (var taken : TAKEN) {
      var variable = "PROPTASTIC_" + taken.name();
      // a blank one counts as not set
      var value = environment.getOrDefault(variable, "").strip();
      if (!value.isEmpty() && !taken.takes().test(value)) {
        wrong.add(new Wrong(variable, value, taken.isnt(), taken.so(), taken.example()));
      }
    }
    return wrong;
  }

  private static Taken whole(String name, String so, String example) {
    return new Taken(name, value -> WHOLE.matcher(value).matches(), "a whole number", so, example);
  }

  private static Taken one(String name, String so, String... values) {
    var listed = List.of(values);
    var last = listed.size() - 1;
    var isnt = String.join(", ", listed.subList(0, last)) + " or " + listed.get(last);
    return new Taken(
        name, value -> listed.contains(value.toLowerCase(Locale.ROOT)), isnt, so, listed.get(0));
  }

  private static boolean seed(String value) {
    return read(() -> Settings.parseSeed(value));
  }

  private static boolean duration(String value) {
    return read(() -> Settings.parseDuration(value));
  }

  private static boolean certainty(String value) {
    try {
      double chance = Double.parseDouble(value);
      return chance > 0 && chance <= Settings.CERTAINTY_AT_MOST;
    } catch (NumberFormatException e) {
      return false;
    }
  }

  /** Only what looks like a token is read as one: anything else leaves replay on or off. */
  private static boolean token(String value) {
    return !Token.looksLike(value) || Token.parse(value).isPresent();
  }

  private static boolean read(Runnable reading) {
    try {
      reading.run();
      return true;
    } catch (IllegalArgumentException | ArithmeticException e) {
      return false;
    }
  }
}
