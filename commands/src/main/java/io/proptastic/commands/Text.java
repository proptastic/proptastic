package io.proptastic.commands;

import java.util.List;
import java.util.regex.Pattern;

/**
 * The words every command writes the same way, as the CLI writes them: counts grouped by commas
 * (decision 72), a word quoted for a shell, a list in English, and the family's glyphs and colours
 * (mutastic's {@code tastic-output}).
 */
public final class Text {
  private Text() {}

  public static final String PASS = "✓";
  public static final String FAIL = "✗";
  public static final String RULE = "─";
  public static final String OPEN = "○";
  public static final String GUTTER = "│";
  public static final String CORNER = "┌─";

  public static final String GREEN = "32";
  public static final String RED = "1;31";
  public static final String AMBER = "33";
  public static final String BLUE = "1;34";
  public static final String CYAN = "36";
  public static final String BOLD = "1";
  public static final String DIM = "2";

  /** How wide a section's rule is drawn, its name included. */
  static final int RULE_WIDTH = 72;

  /** A word a shell reads as it is: ASCII letters and digits, and {@code _./:@%+=,-}. */
  private static final Pattern PLAIN = Pattern.compile("[A-Za-z0-9_./:@%+=,-]+");

  /** {@code text} in colour {@code code}, then the colour reset, when {@code color}. */
  public static String paint(boolean color, String code, String text) {
    return color ? "\u001b[" + code + "m" + text + "\u001b[0m" : text;
  }

  /** {@code 1,204}, as every count in output is (decision 72). */
  public static String thousands(long count) {
    var digits = Long.toUnsignedString(count);
    var out = new StringBuilder();
    for (int at = 0; at < digits.length(); at++) {
      if (at > 0 && (digits.length() - at) % 3 == 0) {
        out.append(',');
      }
      out.append(digits.charAt(at));
    }
    return out.toString();
  }

  /** {@code count} and its noun: {@code 1 try}, {@code 100 tries}. */
  public static String counted(long count, String one, String many) {
    return thousands(count) + " " + (count == 1 ? one : many);
  }

  /**
   * {@code word} as a shell reads it as one word: as it is when it's plain, else in single quotes,
   * a quote in it closed, escaped and opened again.
   */
  public static String quoted(String word) {
    if (PLAIN.matcher(word).matches()) {
      return word;
    }
    return "'" + word.replace("'", "'\\''") + "'";
  }

  /** {@code a}, {@code a and b}, {@code a, b and c}; past ten, the first ten and how many more. */
  public static String listed(List<String> items) {
    if (items.size() > 10) {
      return String.join(", ", items.subList(0, 10)) + ", and " + (items.size() - 10) + " more";
    }
    if (items.size() < 2) {
      return String.join("", items);
    }
    return String.join(", ", items.subList(0, items.size() - 1))
        + " and "
        + items.get(items.size() - 1);
  }

  /** {@code text}, each line set in by four spaces, an empty line left empty, each line ended. */
  static String indented(String text) {
    var out = new StringBuilder();
    text.lines().forEach(line -> out.append(line.isEmpty() ? "" : "    " + line).append('\n'));
    return out.toString();
  }
}
