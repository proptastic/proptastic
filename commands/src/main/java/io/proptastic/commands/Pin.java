package io.proptastic.commands;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Pinning a counterexample in a property's source, as text, never as a parse (decision 54, Java's
 * {@code pin} binding): the pin goes on a line of its own in the chain, {@code
 * .example(…).via("proptastic: c4f1a2b9e")}, after the chain's last {@code .example(…)} or {@code
 * .examples(…)} line, else straight after the {@code forAll(…)} line, indented as the chain's line
 * after {@code forAll(…)}. A chain google-java-format kept on one line, {@code forAll(…).check(x ->
 * …)}, is broken first, before the call the pin goes in front of, its rest four spaces in from the
 * statement, as google-java-format breaks a chain; and a pin past 100 columns puts its {@code
 * .via(…)} on a line of its own, as google-java-format would. A pin is found again by its {@code
 * .via(…)}, wherever the formatter has since moved it. A chain this doesn't edit is refused, never
 * guessed at: the caller prints the line to paste instead.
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

  /** A pin found: the line it starts on (from 1) and its code, on one line. */
  record Found(int line, String text) {}

  /** The pin line's code: the failure's pin line, then {@code .via(…)} with the id. */
  static String pinned(String pin, String id) {
    return pin + ".via(\"proptastic: " + id + "\")";
  }

  /** {@code source} with {@code pin} inserted for {@code id}, in the chain on line {@code at}. */
  static Pinned insert(String source, int at, String pin, String id) throws Refused {
    var lines = lines(source);
    broken(lines, at);
    int place = chainEnd(lines, at);
    // indented as the chain's line after forAll(…), which chainEnd found there
    var next = lines.get(at);
    var indent = next.substring(0, next.length() - next.stripLeading().length());
    var inserted = indent + pinned(pin, id);
    if (inserted.length() > WIDTH) {
      lines.add(place, indent + via(id));
    }
    lines.add(place, inserted.length() > WIDTH ? indent + pin : inserted);
    return new Pinned(joined(source, lines), place + 1, inserted);
  }

  /** google-java-format's width, past which a pin's {@code .via(…)} goes on a line of its own. */
  private static final int WIDTH = 100;

  private static String via(String id) {
    return ".via(\"proptastic: " + id + "\")";
  }

  /**
   * Breaks a chain kept on {@code forAll(…)}'s line, {@code at}, before the call a pin goes in
   * front of: after the line's last {@code .example(…)} or {@code .examples(…)}, else after {@code
   * forAll(…)}. The rest goes on a line of its own, four spaces in from the statement. A line whose
   * chain already goes on to the next line, or that has no chain, is left as it is.
   */
  private static void broken(List<String> lines, int at) {
    var first = at < 1 || at > lines.size() ? "" : lines.get(at - 1);
    int split = splitAt(first);
    if (split < 0 || !first.startsWith(".", split)) {
      return;
    }
    var indent = first.substring(0, first.length() - first.stripLeading().length());
    lines.set(at - 1, first.substring(0, split));
    lines.add(at, indent + "    " + first.substring(split));
  }

  /** Where a chain kept on {@code line} breaks for a pin; -1 with no closed {@code forAll(}. */
  private static int splitAt(String line) {
    int call = line.indexOf("forAll(");
    int close = call < 0 ? -1 : closing(line.substring(call + "forAll".length()));
    return close < 0 ? -1 : afterExamples(line, call + "forAll".length() + close + 1);
  }

  /** Past the last {@code .example(…)} or {@code .examples(…)} in the calls from {@code from}. */
  private static int afterExamples(String line, int from) {
    int split = from;
    int at = from;
    while (at < line.length() && line.charAt(at) == '.') {
      int open = line.indexOf('(', at);
      int end = open < 0 ? -1 : closing(line.substring(open));
      if (end < 0) {
        break;
      }
      var name = line.substring(at, open);
      at = open + end + 1;
      if (name.equals(".example") || name.equals(".examples")) {
        split = at;
      }
    }
    return split;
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

  /**
   * The pin proptastic inserted for {@code id}: an {@code .example(…)} followed by its {@code
   * .via(…)}, with nothing but whitespace between, on one line or several, wherever the formatter
   * moved it; none when other code has come between them.
   */
  static Optional<Found> find(String source, String id) {
    return span(source, id)
        .map(span ->
            new Found(
                lineOf(source, span[0]),
                source.substring(span[0], span[1]).replaceAll("\\s*\\R\\s*", "")));
  }

  /** Where the pin for {@code id} starts and ends in {@code source}; none if it isn't there. */
  private static Optional<int[]> span(String source, String id) {
    var ending = via(id);
    for (int at = source.indexOf(ending); at >= 0; at = source.indexOf(ending, at + 1)) {
      int before = at;
      while (before > 0 && Character.isWhitespace(source.charAt(before - 1))) {
        before--;
      }
      int start = example(source, before);
      if (start >= 0) {
        int end = at + ending.length();
        return commented(source, end) ? Optional.empty() : Optional.of(new int[] {start, end});
      }
    }
    return Optional.empty();
  }

  /**
   * Where the {@code .example(…)} whose call ends just before {@code before} starts; -1 if none.
   */
  private static int example(String source, int before) {
    for (int start = source.lastIndexOf(".example(", before);
        start >= 0;
        start = start == 0 ? -1 : source.lastIndexOf(".example(", start - 1)) {
      int open = start + ".example".length();
      int close = closing(source.substring(open, before));
      if (close >= 0 && open + close + 1 == before) {
        return start;
      }
    }
    return -1;
  }

  /**
   * Whether a comment follows {@code end} on its line: one a person put after the pin changes it,
   * as taking the pin out would lose it.
   */
  private static boolean commented(String source, int end) {
    int lineEnd = source.indexOf('\n', end);
    var after = source.substring(end, lineEnd < 0 ? source.length() : lineEnd).strip();
    return after.startsWith("//") || after.startsWith("/*");
  }

  private static int lineOf(String source, int offset) {
    int line = 1;
    for (int at = 0; at < offset; at++) {
      if (source.charAt(at) == '\n') {
        line++;
      }
    }
    return line;
  }

  /**
   * The line, from 1, that what was on line {@code at} of {@code source} is on now, when only pins
   * proptastic put in above it since have moved it: {@code at} when {@code isIt} holds of that
   * line, else the first line below it that {@code isIt} holds of, no further down than the pins
   * above it can have moved it. A line moved any other way isn't looked for: {@code at} again.
   */
  static int nowAt(String source, int at, Predicate<String> isIt) {
    var lines = lines(source);
    if (at >= 1 && at <= lines.size() && isIt.test(lines.get(at - 1))) {
      return at;
    }
    for (int line = at + 1; line <= lines.size(); line++) {
      if (isIt.test(lines.get(line - 1)) && line - at <= pinnedAbove(lines.subList(0, line - 1))) {
        return line;
      }
    }
    return at;
  }

  /**
   * The most lines the pins in {@code lines} can have added: each its own, from its {@code
   * .example} to its {@code .via}, and one more for a chain kept on one line, which a pin breaks.
   */
  private static int pinnedAbove(List<String> lines) {
    int added = 0;
    int example = 0;
    for (int at = 0; at < lines.size(); at++) {
      example = lines.get(at).contains(".example") ? at : example;
      added += lines.get(at).contains(".via(\"proptastic: ") ? at - example + 2 : 0;
    }
    return added;
  }

  /** Whether {@code source} mentions {@code id} in a {@code proptastic:} {@code .via} at all. */
  static boolean mentions(String source, String id) {
    return source.contains("\"proptastic: " + id + "\"");
  }

  /**
   * {@code source} without the pin for {@code id}, and the pin; none if not there. A line the pin
   * leaves blank goes with it.
   */
  static Optional<Removed> remove(String source, String id) {
    return find(source, id)
        .map(found -> {
          var span = span(source, id).orElseThrow();
          int lineStart = source.lastIndexOf('\n', span[0] - 1) + 1;
          int lineEnd = source.indexOf('\n', span[1]);
          lineEnd = lineEnd < 0 ? source.length() : lineEnd;
          var left = source.substring(lineStart, span[0]) + source.substring(span[1], lineEnd);
          String text;
          if (left.isBlank()) {
            int next = lineEnd < source.length() ? lineEnd + 1 : lineEnd;
            int from = next == lineEnd && lineStart > 0 ? lineStart - 1 : lineStart;
            from =
                from < lineStart && from > 0 && source.charAt(from - 1) == '\r' ? from - 1 : from;
            text = source.substring(0, from) + source.substring(next);
          } else {
            text = source.substring(0, span[0]) + source.substring(span[1]);
          }
          return new Removed(text, found);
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
