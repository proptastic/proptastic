package io.proptastic.commands;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Pinning a counterexample in a property's source, as text, never as a parse (decision 54, Java's
 * {@code pin} binding): the pin goes on a line of its own in the chain, {@code
 * .example(…).via("proptastic: c4f1a2b9e")}, after the chain's last {@code .example(…)} or {@code
 * .examples(…)} line, else straight after the {@code forAll(…)} line, indented as the chain's line
 * after {@code forAll(…)}. A chain this doesn't edit is refused, never guessed at: the caller
 * prints the line to paste instead.
 */
final class Pin {
  private Pin() {}

  /** Why a chain isn't one this edits, in a person's words. */
  static final class Refused extends Exception {
    private static final long serialVersionUID = 1L;

    Refused(String why) {
      super(why);
    }

    String said() {
      return String.valueOf(getMessage());
    }
  }

  /** A pin inserted: the source with it, its line (from 1) and the line as inserted. */
  record Pinned(String text, int line, String inserted) {}

  /** A pinned line found: where it is (from 1) and its text. */
  record Found(int line, String text) {}

  /** The pin line's code: the failure's pin line, then {@code .via(…)} with the id. */
  static String pinned(String pin, String id) {
    return pin + ".via(\"proptastic: " + id + "\")";
  }

  /** {@code source} with {@code pin} inserted for {@code id}, in the chain on line {@code at}. */
  static Pinned insert(String source, int at, String pin, String id) throws Refused {
    var lines = lines(source);
    int place = chainEnd(lines, at);
    // indented as the chain's line after forAll(…), which chainEnd found there
    var next = lines.get(at);
    var inserted =
        next.substring(0, next.length() - next.stripLeading().length()) + pinned(pin, id);
    lines.add(place, inserted);
    return new Pinned(joined(source, lines), place + 1, inserted);
  }

  /**
   * The index of the line a pin goes before, in the chain whose {@code forAll(} is on {@code at}:
   * after the chain's last {@code .example(…)} or {@code .examples(…)}, else after the {@code
   * forAll(…)} line.
   */
  private static int chainEnd(List<String> lines, int at) throws Refused {
    opens(lines, at);
    int after = at;
    for (int index = at; index < lines.size() && chained(lines.get(index)); index++) {
      var trimmed = lines.get(index).stripLeading();
      if (trimmed.startsWith(".example(") || trimmed.startsWith(".examples(")) {
        if (closing(trimmed.substring(trimmed.indexOf('('))) < 0) {
          throw new Refused("the .example(…) on line " + (index + 1) + " spans more than one line");
        }
        after = index + 1;
      }
    }
    return after;
  }

  /** Refuses a chain whose {@code forAll(…)} isn't on line {@code at}, closed, with more after. */
  private static void opens(List<String> lines, int at) throws Refused {
    if (at < 1 || at > lines.size()) {
      throw new Refused("the file is shorter than that now");
    }
    var first = lines.get(at - 1);
    int call = first.indexOf("forAll(");
    if (call < 0) {
      throw new Refused(
          "that line has no forAll( now: the code moved, or the chain is built elsewhere");
    }
    if (closing(first.substring(call + "forAll".length())) < 0) {
      throw new Refused("its forAll(…) call spans more than one line");
    }
    if (at >= lines.size() || !chained(lines.get(at))) {
      throw new Refused("its chain doesn't go on to a line of its own after forAll(…)");
    }
  }

  private static boolean chained(String line) {
    return line.stripLeading().startsWith(".");
  }

  /** Where the parenthesis {@code text} opens with closes, strings skipped; -1 if it doesn't. */
  static int closing(String text) {
    var reading = new Reading();
    for (int at = 0; at < text.length(); at++) {
      if (reading.closes(text.charAt(at))) {
        return at;
      }
    }
    return -1;
  }

  /** How far into a call's text: the parentheses open, and the string or character it's in. */
  private static final class Reading {
    private int depth;
    private char quote;
    private boolean escaped;

    /** Reads {@code character}; whether it closes the parenthesis the text opened with. */
    boolean closes(char character) {
      if (quote != 0) {
        if (escaped) {
          escaped = false;
        } else if (character == '\\') {
          escaped = true;
        } else if (character == quote) {
          quote = 0;
        }
        return false;
      }
      if (character == '"' || character == '\'') {
        quote = character;
      } else if (character == '(') {
        depth++;
      } else if (character == ')') {
        depth = Math.max(0, depth - 1);
        return depth == 0;
      }
      return false;
    }
  }

  /** The line proptastic pinned for {@code id}, as it inserted it. */
  static Optional<Found> find(String source, String id) {
    var ending = ".via(\"proptastic: " + id + "\")";
    var lines = lines(source);
    for (int index = 0; index < lines.size(); index++) {
      var trimmed = lines.get(index).strip();
      if (!trimmed.endsWith(ending) || !trimmed.startsWith(".example(")) {
        continue;
      }
      var call = trimmed.substring(".example".length(), trimmed.length() - ending.length());
      if (closing(call) == call.length() - 1) {
        return Optional.of(new Found(index + 1, lines.get(index)));
      }
    }
    return Optional.empty();
  }

  /** Whether {@code source} mentions {@code id} in a {@code proptastic:} {@code .via} at all. */
  static boolean mentions(String source, String id) {
    return source.contains("\"proptastic: " + id + "\"");
  }

  /** {@code source} without the line pinned for {@code id}, and the line; none if not there. */
  static Optional<Removed> remove(String source, String id) {
    return find(source, id)
        .map(
            found -> {
              var lines = lines(source);
              lines.remove(found.line() - 1);
              return new Removed(joined(source, lines), found);
            });
  }

  /** The source with a pinned line taken out, and the line. */
  record Removed(String text, Found found) {}

  private static List<String> lines(String source) {
    var lines = new ArrayList<>(Arrays.asList(source.split("\r?\n", -1)));
    if (source.endsWith("\n")) {
      lines.remove(lines.size() - 1);
    }
    return lines;
  }

  private static String joined(String source, List<String> lines) {
    var ending = source.contains("\r\n") ? "\r\n" : "\n";
    return String.join(ending, lines) + (source.endsWith("\n") ? ending : "");
  }
}
