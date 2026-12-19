package io.proptastic.core;

import io.proptastic.Internal;
import java.util.Map;

/**
 * What {@code classify} counted, as Hedgehog's aligned bars: printed under a failure, or on a pass
 * when asked ({@code PROPTASTIC_STATISTICS=on}), never on a pass otherwise. Labels keep the order
 * the property first used them, so two runs compare line for line.
 *
 * <pre>
 *   classify      tries
 *   empty             6    6.0%  █▏
 *   1 to 9           71   71.0%  ██████████████▏
 * </pre>
 */
@Internal
public final class Statistics {
  private Statistics() {}

  /** The system property that turns on a pass's statistics, {@code proptastic.statistics}. */
  public static final String SETTING = Setting.STATISTICS.property();

  /** The environment variable that turns on a pass's statistics, {@code PROPTASTIC_STATISTICS}. */
  public static final String ENV = Setting.STATISTICS.env();

  /** The most cells a bar takes, at 100%. */
  static final int CELLS = 20;

  private static final String EIGHTHS = " ▏▎▍▌▋▊▉";

  /** Whether a passing property should print its table. */
  public static boolean onRequest() {
    return onRequest(System.getenv());
  }

  /** {@link #onRequest()}, with {@code environment} in place of the process's. */
  static boolean onRequest(Map<String, String> environment) {
    var said = Setting.STATISTICS.value(environment);
    return said != null
        && (said.equalsIgnoreCase("on") || said.equals("1") || said.equalsIgnoreCase("true"));
  }

  /** The table, each line indented two spaces; {@code tries} is what the shares are of. */
  public static String table(Map<String, Integer> counts, int tries) {
    int label =
        Math.max(
                "classify".length(),
                counts.keySet().stream().mapToInt(String::length).max().orElse(0))
            + 4;
    var out = new StringBuilder();
    out.append("  ").append(pad("classify", label)).append("tries");
    counts.forEach((name, count) -> {
      double share = tries == 0 ? 0 : 100.0 * count / tries;
      out.append("\n  ")
          .append(pad(name, label))
          .append(Plain.format("%,5d %6.1f%%  %s", count, share, bar(share)).stripTrailing());
    });
    return out.toString();
  }

  /**
   * The sizes table (decision 100), each line indented two spaces: each sized draw, or the values
   * of a kind inside one, and the 50th, 90th and 99th percentiles of the sizes drawn.
   *
   * <pre>
   *   sizes            p50   p90   p99
   *   xs                 5    15    30
   *   strings in xs      6    16    33
   * </pre>
   */
  public static String sizes(Map<String, int[]> rows) {
    int label =
        Math.max("sizes".length(), rows.keySet().stream().mapToInt(String::length).max().orElse(0))
            + 4;
    var out = new StringBuilder();
    out.append("  ").append(pad("sizes", label)).append("  p50   p90   p99");
    rows.forEach((name, row) ->
        out.append("\n  ")
            .append(pad(name, label))
            .append(Plain.format("%,5d %,5d %,5d", row[0], row[1], row[2])));
    return out.toString();
  }

  /**
   * The header a passing table goes under: {@code moneyIsConserved passed 100 tries · 4 discarded}.
   */
  public static String passed(String name, int tries, int discarded) {
    return Plain.format(
        "%s passed %,d %s%s",
        name,
        tries,
        tries == 1 ? "try" : "tries",
        discarded == 0 ? "" : Plain.format(" · %,d discarded", discarded));
  }

  static String bar(double share) {
    var eighths = (int) Math.round(share / 100 * CELLS * 8);
    return "█".repeat(eighths / 8)
        + (eighths % 8 == 0 ? "" : String.valueOf(EIGHTHS.charAt(eighths % 8)));
  }

  private static String pad(String text, int width) {
    return text + " ".repeat(Math.max(1, width - text.length()));
  }
}
