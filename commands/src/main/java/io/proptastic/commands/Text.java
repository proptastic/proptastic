package io.proptastic.commands;

import io.proptastic.core.Plain;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The words every command writes the same way, as the CLI writes them: counts grouped by commas, a
 * word quoted for a shell, a list in English, the glyphs and their colours (mutastic's).
 */
public final class Text {
  private Text() {}

  public static final String PASS = "✓";
  public static final String FAIL = "✗";
  public static final String OPEN = "○";
  public static final String RULE = "─";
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

  private static final Pattern PLAIN = Pattern.compile("[A-Za-z0-9_./:@%+=,-]+");

  /** {@code text} in colour {@code code} when {@code color}, else as it is. */
  public static String paint(boolean color, String code, String text) {
    return color ? "\u001b[" + code + "m" + text + "\u001b[0m" : text;
  }

  /** {@code 1,204}, as every count in output is (decision 72). */
  public static String thousands(long count) {
    return Plain.format("%,d", count);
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

  /** A section's heading: its name, then a rule to the section's width. */
  static String heading(String name) {
    return name + RULE.repeat(RULE_WIDTH - name.length());
  }

  /** {@code text}, each line set in by four spaces, an empty line left empty. */
  static String indented(String text) {
    var out = new StringBuilder();
    for (var line : text.split("\n", -1)) {
      out.append(line.isEmpty() ? "" : "    " + line).append('\n');
    }
    // split keeps the empty string after a final line break, which isn't a line
    return text.endsWith("\n") ? out.substring(0, out.length() - 1) : out.toString();
  }

  /** {@code 2.5s}, {@code 45s}, {@code 31m}, {@code 2h05m}: a time as a person says it. */
  public static String elapsed(Duration took) {
    long seconds = took.toSeconds();
    if (seconds < 10) {
      long tenths = took.toMillis() / 100;
      return (tenths / 10) + "." + (tenths % 10) + "s";
    }
    if (seconds < 60) {
      return seconds + "s";
    }
    if (seconds < 3600) {
      return seconds / 60 + "m" + unit(seconds % 60, "s");
    }
    return seconds / 3600 + "h" + unit(seconds % 3600 / 60, "m");
  }

  private static String unit(long amount, String unit) {
    return amount == 0 ? "" : Plain.format("%02d%s", amount, unit);
  }

  /** A count read at a glance: {@code 1,204}, and from a million {@code 2.1M}. */
  public static String count(long count) {
    return count < 1_000_000 ? thousands(count) : Plain.format("%.1fM", count / 1_000_000.0);
  }

  /** {@code count} of {@code total} as a percentage, to one place below 10%: 36%, 0.4%. */
  static String share(long count, long total) {
    if (total == 0) {
      return "0%";
    }
    double percent = count * 100.0 / total;
    if (percent >= 10 || percent == 0) {
      return Plain.format("%.0f%%", percent);
    }
    var one = Plain.format("%.1f", percent);
    return (one.endsWith(".0") ? one.substring(0, one.length() - 2) : one) + "%";
  }

  /**
   * {@code path} as typed from {@code here}: relative when it's within {@code here}, else whole,
   * each with its links resolved, as {@code /tmp} is {@code /private/tmp} on macOS.
   */
  public static String shown(Path path, Path here) {
    var resolved = real(path);
    var base = real(here);
    if (resolved.equals(base)) {
      return ".";
    }
    return resolved.startsWith(base) ? base.relativize(resolved).toString() : resolved.toString();
  }

  /** {@code path} with its nearest directory that exists resolved, and the rest as it is. */
  static Path real(Path path) {
    var absolute = path.toAbsolutePath().normalize();
    for (var base = absolute; base != null; base = base.getParent()) {
      if (Files.exists(base)) {
        try {
          return base.toRealPath().resolve(base.relativize(absolute));
        } catch (java.io.IOException e) {
          return absolute;
        }
      }
    }
    return absolute;
  }
}
