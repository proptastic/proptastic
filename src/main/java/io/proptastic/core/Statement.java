package io.proptastic.core;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The statement a line of source is part of, on one line, as a failure's source line shows it
 * (decision 191): {@code assertThat(sorted).hasSameSizeAs(xs)} for a chain javac records on its
 * last line, {@code .hasSameSizeAs(xs);}, or for an assertion written inside the check on the line
 * that opens it, {@code .check(xs -> assertEquals(2, xs.size()));}. Its lines are joined until its
 * brackets close, its comments and its closing {@code ;} go, and a statement longer than {@value
 * #MOST} lines ends in {@code …}. Strings, characters and comments are skipped when brackets are
 * counted, so a {@code ")"} in a string closes nothing.
 */
final class Statement {
  /** The most lines a statement is read across, above its line and below. */
  static final int MOST = 8;

  /** The check's opening on a line, as a lambda's or a closure's: what the statement follows. */
  private static final Pattern CHECK =
      Pattern.compile(
          "^.*?\\.check\\s*(?:\\(\\s*(?<params>\\([^()]*\\)|[\\w\\s,]*)\\s*->"
              + "|\\{(?:\\s*(?<closure>[\\w\\s,]*)\\s*->)?)\\s*");

  private Statement() {}

  /** The statement at line {@code number} of {@code lines}, counted from 1; none on a blank. */
  static Optional<String> at(List<String> lines, int number) {
    return at(lines, number, false);
  }

  /**
   * The statement at line {@code number} of {@code lines}, counted from 1, read from after the
   * line's first arrow when the frame is a lambda's ({@code lambda}): {@code assertThrows(…, () ->
   * assertEquals(2, xs.size()))} failed in {@code assertEquals}.
   */
  static Optional<String> at(List<String> lines, int number, boolean lambda) {
    if (number < 1 || number > lines.size()) {
      return Optional.empty();
    }
    var head = above(lines, number - 1, lambda);
    var text = new StringBuilder(String.join("", head));
    int next = number;
    while (continues(text, lines, next) && head.size() + next - number < MOST) {
      join(text, code(lines.get(next)).strip());
      next++;
    }
    var said = closed(text.toString());
    if (said.isEmpty()) {
      return Optional.empty();
    }
    return Optional.of(depth(said) > 0 ? said + " …" : said);
  }

  /**
   * Line {@code index} and the lines of its chain above it, each stripped: a line that starts with
   * a call, {@code .isEqualTo(2)}, follows the one above it, up to a lambda's arrow there.
   */
  private static Deque<String> above(List<String> lines, int index, boolean lambda) {
    var pieces = new ArrayDeque<String>();
    var line = code(lines.get(index)).strip();
    int arrow = line.indexOf("->");
    if (lambda && arrow >= 0) {
      line = line.substring(arrow + 2).strip();
    }
    pieces.add(CHECK.matcher(line).replaceFirst(""));
    for (int at = index - 1; at >= 0 && chained(pieces.getFirst()) && pieces.size() < MOST; at--) {
      pieces.addFirst(opened(code(lines.get(at)).strip()));
    }
    return pieces;
  }

  /**
   * {@code piece} from after its last lambda still open at its end, {@code .check(xs ->
   * assertThat(xs)}, where the chain below it starts; whole where each lambda closes on it, as
   * {@code .map(cents -> cents + fee)} in a chain does.
   */
  private static String opened(String piece) {
    for (int arrow = piece.lastIndexOf("->");
        arrow >= 0;
        arrow = piece.lastIndexOf("->", arrow - 1)) {
      var body = piece.substring(arrow + 2);
      if (depth(body) >= 0) {
        return body.strip();
      }
    }
    return piece;
  }

  /** Whether {@code piece} carries on the call above it. */
  private static boolean chained(String piece) {
    return piece.startsWith(".") || piece.startsWith("?.");
  }

  /** Whether the statement in {@code text} goes on at line {@code index}, counted from 0. */
  private static boolean continues(CharSequence text, List<String> lines, int index) {
    if (index >= lines.size()) {
      return false;
    }
    return depth(text) > 0 || chained(lines.get(index).strip());
  }

  /** {@code piece} after {@code text}, with a space between but where a bracket or call meets. */
  private static void join(StringBuilder text, String piece) {
    if (piece.isEmpty()) {
      return;
    }
    var tight =
        text.isEmpty()
            || "([".indexOf(text.charAt(text.length() - 1)) >= 0
            || ").]".indexOf(piece.charAt(0)) >= 0;
    text.append(tight ? "" : " ").append(piece);
  }

  /**
   * {@code text} without the brackets it closes that it didn't open, a lambda's or a call's from
   * the line before, and without its closing {@code ;}.
   */
  private static String closed(String text) {
    var said = text.strip();
    while (said.endsWith(";") || (depth(said) < 0 && closes(said))) {
      said = said.substring(0, said.length() - 1).strip();
    }
    return said;
  }

  private static boolean closes(String text) {
    return ")]}".indexOf(text.charAt(text.length() - 1)) >= 0;
  }

  /** {@code line} without a {@code //} comment at its end. */
  static String code(String line) {
    var scan = new Scan(line);
    while (scan.more()) {
      if (scan.comment()) {
        return line.substring(0, scan.at);
      }
      scan.step();
    }
    return line;
  }

  /** The brackets {@code text} opens less those it closes, outside strings and characters. */
  static int depth(CharSequence text) {
    var scan = new Scan(text);
    int depth = 0;
    while (scan.more()) {
      char at = text.charAt(scan.at);
      // a quote isn't a bracket, and the step skips what it quotes
      depth += "([{".indexOf(at) >= 0 ? 1 : ")]}".indexOf(at) >= 0 ? -1 : 0;
      scan.step();
    }
    return depth;
  }

  /** A walk along a line that steps over strings and character literals whole. */
  private static final class Scan {
    private final CharSequence text;
    private int at;

    Scan(CharSequence text) {
      this.text = text;
    }

    boolean more() {
      return at < text.length();
    }

    boolean comment() {
      return text.charAt(at) == '/' && at + 1 < text.length() && text.charAt(at + 1) == '/';
    }

    /** Whether a string or a character literal starts here; Rust's {@code 'a} lifetime doesn't. */
    boolean quote() {
      char here = text.charAt(at);
      if (here == '"') {
        return true;
      }
      return here == '\''
          && at + 2 < text.length()
          && (text.charAt(at + 1) == '\\' || text.charAt(at + 2) == '\'');
    }

    void skipQuoted() {
      char quote = text.charAt(at++);
      while (more() && text.charAt(at) != quote) {
        at += text.charAt(at) == '\\' ? 2 : 1;
      }
      at++;
    }

    void step() {
      if (quote()) {
        skipQuoted();
      } else {
        at++;
      }
    }
  }
}
