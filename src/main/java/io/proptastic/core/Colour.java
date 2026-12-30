package io.proptastic.core;

import io.proptastic.Internal;
import java.lang.reflect.Method;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Colour where a person reads a terminal, and nothing for anyone else. proptastic writes its lines
 * plain, then paints the shapes it knows: colour is only ever added, so stripping it gives back the
 * plain text, byte for byte, and a reader without colour loses nothing. The palette and its roles
 * are mutastic's, so the family looks like one: green for what passed, red only on the word that
 * says something failed, amber for a warning, cyan for what to copy, dim for labels.
 *
 * <p>{@code PROPTASTIC_COLOR} chooses: {@code always}, {@code never}, or {@code auto}, the default.
 * Auto colours when {@code NO_COLOR} isn't set, {@code TERM} isn't {@code dumb}, and no agent or
 * mutastic is reading, and either {@code FORCE_COLOR} asks for it or what reads the output is known
 * to render it and keep it out of files: the test's own terminal, or IntelliJ IDEA's test runner.
 * Gradle and Maven aren't: they pipe a test's output to their console and write the same text into
 * their XML and HTML reports, where colour shows as {@code ?[1;31m}, so auto leaves them plain.
 */
@Internal
public final class Colour {
  private Colour() {}

  /** What passed or is done. */
  static final String GREEN = "32";

  /** What failed: only the word that says so. */
  static final String RED = "1;31";

  /** A warning, or what needs a look. */
  static final String AMBER = "33";

  /** What to copy: a pin line, a rerun command, a seed, a version. */
  static final String CYAN = "36";

  static final String BOLD = "1";

  /** A label, or what's said by the way. */
  static final String DIM = "2";

  private static final Pattern ANSI = Pattern.compile("\u001b\\[[0-9;]*m");

  /** Whether proptastic's lines are painted, as {@code PROPTASTIC_COLOR} and the place say. */
  public static boolean on() {
    return on(System.getenv(), terminal(), intellij());
  }

  /**
   * {@link #on()}, with the environment, whether stdout is a terminal, and whether IntelliJ's test
   * runner is running given.
   */
  static boolean on(Map<String, String> environment, boolean terminal, boolean intellij) {
    var chosen = chosen(environment);
    if (chosen.isPresent()) {
      return chosen.get();
    }
    if (plainForReaders(environment)) {
      return false;
    }
    var force = environment.getOrDefault("FORCE_COLOR", "");
    if (!force.isEmpty()) {
      return !force.equals("0") && !force.equalsIgnoreCase("false");
    }
    return terminal || intellij;
  }

  /** {@code always} or {@code never}, if the setting says either; empty for {@code auto}. */
  private static Optional<Boolean> chosen(Map<String, String> environment) {
    var said = Setting.COLOR.value(environment);
    var choice = said == null ? "auto" : said.toLowerCase(Locale.ROOT);
    return switch (choice) {
      case "always" -> Optional.of(true);
      case "never" -> Optional.of(false);
      case "auto" -> Optional.empty();
      default ->
          throw new IllegalArgumentException(
              Plain.format(
                  "%s is %s: it takes auto, always or never", Setting.COLOR.where(), said));
    };
  }

  /**
   * Whether whoever reads the text needs it plain: an agent or mutastic, which parse it, or a
   * person who said so with {@code NO_COLOR} or a terminal that can't show it.
   */
  private static boolean plainForReaders(Map<String, String> environment) {
    return Agent.on(environment)
        || Setting.MUTANT.value(environment) != null
        || !environment.getOrDefault("NO_COLOR", "").isEmpty()
        || "dumb".equals(environment.get("TERM"));
  }

  /** {@code text} without its colour: what a reader without it sees. */
  public static String stripped(String text) {
    return ANSI.matcher(text).replaceAll("");
  }

  /** {@code text} painted when colour is {@link #on()}, else as it is. */
  public static String painted(String text) {
    return on() ? paint(text) : text;
  }

  /** {@code text} with each shape proptastic prints painted. */
  static String paint(String text) {
    var lines = text.split("\n", -1);
    var out = new StringBuilder();
    String key = "";
    for (int i = 0; i < lines.length; i++) {
      if (i > 0) {
        out.append('\n');
      }
      var line = lines[i];
      var fact = Shapes.FACT.matcher(line);
      if (fact.matches()) {
        key = fact.group("key");
        out.append(fact.group("indent"))
            .append(code(DIM, key + ":"))
            .append(value(key, fact.group("value")));
      } else if (!key.isEmpty() && line.startsWith("    ")) {
        out.append(value(key, line)); // a stacked value, under its key
      } else {
        key = "";
        out.append(Shapes.line(line));
      }
    }
    return out.toString();
  }

  /** A fact's value, as its key says: the input bold, what to copy cyan, a comment dim. */
  private static String value(String key, String value) {
    if (value.isBlank()) {
      return value;
    }
    return switch (key) {
      case "pin it", "replay", "rerun", "saved" -> cyanOutsideComment(value);
      case "shrunk steps" -> Shapes.step(value);
      default -> boldOutsideComment(value);
    };
  }

  private static String boldOutsideComment(String value) {
    return outsideComment(value, part -> code(BOLD, part));
  }

  private static String cyanOutsideComment(String value) {
    return outsideComment(value, part -> code(CYAN, part));
  }

  /** {@code value} painted after its indent and up to a trailing {@code // …}, dimmed. */
  private static String outsideComment(String value, UnaryOperator<String> paint) {
    int indent = value.length() - value.stripLeading().length();
    var shown = value.substring(indent);
    if (shown.startsWith("// ")) {
      return value.substring(0, indent) + code(DIM, shown); // a stacked comment, a line its own
    }
    var comment = Shapes.COMMENT.matcher(shown);
    return comment.matches()
        ? value.substring(0, indent)
            + paint.apply(comment.group("value"))
            + code(DIM, comment.group("comment"))
        : value.substring(0, indent) + paint.apply(shown);
  }

  /** {@code text} in {@code sgr}, then the colour reset; nothing to paint stays nothing. */
  static String code(String sgr, String text) {
    return text.isEmpty() ? text : "\u001b[" + sgr + "m" + text + "\u001b[0m";
  }

  /**
   * The line {@code matcher} matched, each named group painted with the code after it: {@code
   * painted(header, "test", BOLD, "failed", RED)}. The text between the groups is kept as it is.
   */
  static String painted(Matcher matcher, String... groupsAndCodes) {
    var out = new StringBuilder();
    var line = matcher.group();
    int at = 0;
    for (int i = 0; i < groupsAndCodes.length; i += 2) {
      var group = groupsAndCodes[i];
      int start = matcher.start(group);
      if (start >= 0) {
        out.append(line, at, start).append(code(groupsAndCodes[i + 1], matcher.group(group)));
        at = matcher.end(group);
      }
    }
    return out.append(line.substring(at)).toString();
  }

  // Since JDK 22 System.console() is there even when output is redirected, so isTerminal() is what
  // answers there. The null check stays for 17 to 21, where null means no terminal.
  @SuppressWarnings("SystemConsoleNull")
  private static boolean terminal() {
    var console = System.console();
    if (console == null) {
      return false;
    }
    try {
      // JDK 22 and later: a console is there even when stdout is redirected, so ask it
      Method isTerminal = console.getClass().getMethod("isTerminal");
      return Boolean.TRUE.equals(isTerminal.invoke(console));
    } catch (ReflectiveOperationException e) {
      return true; // before 22 there's a console only when stdin and stdout are a terminal
    }
  }

  /** IntelliJ IDEA's test runner, whose test pane renders colour: it sets this for its runs. */
  private static boolean intellij() {
    return System.getProperty("idea.test.cyclic.buffer.size") != null;
  }
}
