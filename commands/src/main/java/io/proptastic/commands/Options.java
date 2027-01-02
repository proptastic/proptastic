package io.proptastic.commands;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * What a command was asked, by the CLI's names for its options, {@code only} for {@code --only}:
 * each option's values, as a build plugin read them from its own settings and the command line. The
 * words a command takes that aren't options, {@code explain}'s property and outcome and {@code
 * example}'s id, are read the same way, as {@code property}, {@code outcome} and {@code id}.
 */
public final class Options {
  /**
   * Each command's options, as the contract's {@code commands} has them, but those {@link
   * #LEFT_OUT} names: a build plugin runs its own edition's build, and its own host's. {@code
   * ContractTest} holds this to the contract, so the plugins, which take their options from here,
   * can't drift from the CLI.
   */
  public static final Map<String, List<String>> COMMANDS =
      Map.of(
          "run",
          List.of(
              "profile",
              "seed",
              "tries",
              "only",
              "at",
              "skip",
              "replay",
              "no-shrink",
              "statistics",
              "tokens",
              "report",
              "format",
              "color"),
          "fuzz",
          List.of(
              "for",
              "tries",
              "seed",
              "only",
              "at",
              "skip",
              "cover",
              "workers",
              "progress",
              "report",
              "format",
              "color"),
          "explain",
          List.of("at", "format", "color"),
          "example",
          List.of("propose", "reason", "accept", "remove", "prune", "format", "color"),
          "corpus",
          List.of("merge", "prune", "only", "skip", "format", "color"),
          "doctor",
          List.of("format", "color"));

  /** The words each command takes beside its options, as the CLI's synopsis has them. */
  public static final Map<String, List<String>> WORDS =
      Map.of(
          "run", List.of(),
          "fuzz", List.of(),
          "explain", List.of("property", "outcome"),
          "example", List.of("id"),
          "corpus", List.of(),
          "doctor", List.of());

  /** The options of the CLI's no build plugin takes, and why. */
  public static final Map<String, String> LEFT_OUT =
      Map.of(
          "edition",
          "a build plugin runs its own edition's build, Java's",
          "host",
          "a build plugin runs the build it's in, Gradle's or Maven's (decision 132)");

  /**
   * The options that are flags, given or not; the rest take a value. {@code replay} may have one, a
   * replay token ({@link Replay}).
   */
  public static final List<String> FLAGS =
      List.of(
          "replay", "no-shrink", "statistics", "tokens", "propose", "accept", "remove", "prune");

  /** The options given more than once, each value its own. */
  public static final List<String> REPEATED = List.of("only", "at", "skip", "report");

  private final Map<String, List<String>> given;

  private Options(Map<String, List<String>> given) {
    this.given = given;
  }

  /** {@code given}, by the CLI's names; a flag's value {@code true} or empty, given. */
  public static Options of(Map<String, List<String>> given) {
    var kept = new LinkedHashMap<String, List<String>>();
    given.forEach((name, values) -> {
      var present = values.stream().filter(value -> !value.isBlank() || FLAGS.contains(name));
      var listed = present.toList();
      if (!listed.isEmpty()) {
        kept.put(name, listed);
      }
    });
    return new Options(kept);
  }

  /**
   * {@code command}'s options and words as a build plugin's properties give them, {@code property}
   * reading {@code proptastic.<name>}, the name in camel case: a repeated option's values a comma
   * apart, a comma inside parentheses kept, as an id's parameters have one.
   */
  public static Options asked(String command, Function<String, @Nullable String> property) {
    var given = new LinkedHashMap<String, List<String>>();
    var names = new ArrayList<String>(COMMANDS.getOrDefault(command, List.of()));
    names.addAll(WORDS.getOrDefault(command, List.of()));
    for (var name : names) {
      var value = property.apply("proptastic." + camel(name));
      if (value != null) {
        given.put(name, REPEATED.contains(name) ? split(value) : List.of(value));
      }
    }
    return of(given);
  }

  /**
   * The line as the CLI would have it typed: the command, each word it takes as the option of its
   * name, {@code --property=X}, as a plugin spells it, then each option given.
   */
  public static List<String> args(String command, Options options) {
    var args = new ArrayList<String>();
    args.add(command);
    for (var word : WORDS.getOrDefault(command, List.of())) {
      options.value(word).ifPresent(value -> args.add("--" + word + "=" + value));
    }
    for (var name : COMMANDS.getOrDefault(command, List.of())) {
      if (FLAGS.contains(name)) {
        if (options.flag(name)) {
          args.add("--" + name + Replay.said(name, options));
        }
      } else {
        options.values(name).forEach(value -> args.add("--" + name + "=" + value));
      }
    }
    return args;
  }

  /** {@code a,b(int, int)} as {@code a} and {@code b(int, int)}. */
  public static List<String> split(String value) {
    var values = new ArrayList<String>();
    int depth = 0;
    var current = new StringBuilder();
    for (int at = 0; at < value.length(); at++) {
      char character = value.charAt(at);
      depth += character == '(' ? 1 : character == ')' ? -1 : 0;
      if (character == ',' && depth <= 0) {
        values.add(current.toString().strip());
        current.setLength(0);
      } else {
        current.append(character);
      }
    }
    values.add(current.toString().strip());
    return values.stream().filter(each -> !each.isEmpty()).toList();
  }

  /** An option's value, when it was given. */
  public Optional<String> value(String name) {
    var values = given.getOrDefault(name, List.of());
    return values.isEmpty() ? Optional.empty() : Optional.of(values.get(values.size() - 1));
  }

  /** A repeated option's values, in order. */
  public List<String> values(String name) {
    return given.getOrDefault(name, List.of());
  }

  /** Whether a flag was given, and not as {@code false}. */
  public boolean flag(String name) {
    return value(name).map(value -> !value.equalsIgnoreCase("false")).orElse(false);
  }

  /**
   * The option's name as a build plugin spells it, a Java name: {@code no-shrink} is {@code
   * noShrink}.
   */
  public static String camel(String name) {
    var out = new StringBuilder();
    boolean upper = false;
    for (int at = 0; at < name.length(); at++) {
      char character = name.charAt(at);
      if (character == '-') {
        upper = true;
      } else {
        out.append(upper ? Character.toUpperCase(character) : character);
        upper = false;
      }
    }
    return out.toString();
  }

  /** {@code noShrink} as the CLI spells it, {@code no-shrink}. */
  public static String dashed(String camel) {
    return camel.replaceAll("(?<upper>[A-Z])", "-${upper}").toLowerCase(Locale.ROOT);
  }
}
