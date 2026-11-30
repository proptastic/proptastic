package io.proptastic.core;

import java.util.List;

/**
 * The block a failure adds under the assertion's own message: a header, then facts with their keys
 * right-aligned, the colon after each key, as mutastic aligns its summary.
 *
 * <pre>
 * sortBySetKeepsSize failed after 2 tries (seed 0x1ba2e4772f7cf8cc)
 *   shrunk counterexample: xs = [0, 0]
 *                  pin it: .example(List.of(0, 0))
 * </pre>
 *
 * The counterexample key is always the longest, so its line keeps the two-space indent mutastic
 * reads. When a value spans lines, or a counterexample or pin line passes the width, every fact
 * stacks: the key on its own line, the value four spaces in below (Truth's rule). A rerun line is a
 * command to copy, so its length alone doesn't stack the block.
 */
public final class Report {
  private Report() {}

  /** One fact: a fixed key and a value from this run. */
  public record Fact(String key, String value) {}

  public static final String RERUN = "rerun";

  /** The width a line may reach unless {@code COLUMNS} says otherwise. */
  public static final int WIDTH_BY_DEFAULT = 100;

  /** The narrowest width {@code COLUMNS} can set. */
  public static final int NARROWEST = 40;

  /** The width a line may reach before the block stacks: {@code COLUMNS}, else 100. */
  public static int width() {
    var columns = System.getenv("COLUMNS");
    try {
      return columns == null
          ? WIDTH_BY_DEFAULT
          : Math.max(NARROWEST, Integer.parseInt(columns.strip()));
    } catch (NumberFormatException e) {
      return WIDTH_BY_DEFAULT;
    }
  }

  /**
   * Whether every fact goes key-on-one-line, value below: when a value spans lines, or a line other
   * than {@code rerun}, which is for copying, would pass the width.
   */
  public static boolean stacks(List<Fact> facts, int width) {
    int key = facts.stream().mapToInt(fact -> fact.key().length()).max().orElse(0);
    return stacked(facts, key, width);
  }

  private static boolean stacked(List<Fact> facts, int key, int width) {
    return facts.stream()
        .anyMatch(
            fact ->
                fact.value().contains("\n")
                    || (!fact.key().equals(RERUN) && 2 + key + 2 + fact.value().length() > width));
  }

  /** The header, the facts, then any {@code !} warnings, which take no part in the alignment. */
  public static String block(String header, List<Fact> facts, List<String> warnings, int width) {
    int key = facts.stream().mapToInt(fact -> fact.key().length()).max().orElse(0);
    boolean stacked = stacked(facts, key, width);
    var out = new StringBuilder(header);
    for (var fact : facts) {
      out.append('\n');
      if (stacked) {
        out.append("  ").append(fact.key()).append(':');
        fact.value().lines().forEach(line -> out.append("\n    ").append(line));
      } else {
        out.append("  ")
            .append(" ".repeat(key - fact.key().length()))
            .append(fact.key())
            .append(": ")
            .append(fact.value());
      }
    }
    for (var warning : warnings) {
      out.append("\n  ! ").append(warning.replace("\n", "\n    "));
    }
    return out.toString();
  }
}
