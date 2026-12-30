package io.proptastic.core;

import io.proptastic.Internal;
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
 * A counterexample holding a record ends with a note naming its components, {@code order = new
 * Order(0, 1, 1) // Order(held, quantity, limit)}.
 *
 * <p>The counterexample key is always the longest, so its line keeps the two-space indent mutastic
 * reads. When a value spans lines, or a counterexample or pin line passes the width, every fact
 * stacks: the key on its own line, the value four spaces in below (Truth's rule). A rerun or a
 * replay line is a command to copy, so its length alone doesn't stack the block.
 */
@Internal
public final class Report {
  private Report() {}

  /**
   * One fact: a fixed key and a value from this run, and a note shown after it as a Java comment,
   * {@code // Order(held, quantity, limit)}, or empty. The note is for reading, not pasting, so it
   * doesn't count toward the width: the value alone decides whether the block stacks.
   */
  @Internal
  public record Fact(String key, String value, String note) {
    /** A fact with no note. */
    public Fact(String key, String value) {
      this(key, value, "");
    }
  }

  /** The key of the fact that says how to run the failing test again. */
  public static final String RERUN = "rerun";

  /** The key of the fact that says how to run the failing input again, and no other. */
  public static final String REPLAY = "replay";

  /** The facts to copy, whose length alone doesn't stack the block. */
  private static final java.util.Set<String> COPIED = java.util.Set.of(RERUN, REPLAY);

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
   * than {@code rerun} and {@code replay}, which are for copying, would pass the width.
   */
  public static boolean stacks(List<Fact> facts, int width) {
    int key = facts.stream().mapToInt(fact -> fact.key().length()).max().orElse(0);
    return stacked(facts, key, width);
  }

  private static boolean stacked(List<Fact> facts, int key, int width) {
    return facts.stream()
        .anyMatch(fact ->
            fact.value().contains("\n")
                || (!COPIED.contains(fact.key()) && 2 + key + 2 + fact.value().length() > width));
  }

  /** The header, the facts, then any {@code !} warnings, which take no part in the alignment. */
  public static String block(String header, List<Fact> facts, List<String> warnings, int width) {
    int key = facts.stream().mapToInt(fact -> fact.key().length()).max().orElse(0);
    boolean stacked = stacked(facts, key, width);
    var out = new StringBuilder(header);
    for (var fact : facts) {
      append(out, fact, key, stacked);
    }
    for (var warning : warnings) {
      out.append("\n  ! ").append(warning.replace("\n", "\n    "));
    }
    return out.toString();
  }

  /** One fact: stacked, its key on a line and its value below; else aligned on {@code key}. */
  private static void append(StringBuilder out, Fact fact, int key, boolean stacked) {
    out.append('\n');
    if (stacked) {
      out.append("  ").append(fact.key()).append(':');
      fact.value().lines().forEach(line -> out.append("\n    ").append(line));
      if (!fact.note().isEmpty()) {
        out.append("\n    // ").append(fact.note());
      }
      return;
    }
    out.append("  ")
        .append(" ".repeat(key - fact.key().length()))
        .append(fact.key())
        .append(": ")
        .append(fact.value());
    if (!fact.note().isEmpty()) {
      out.append("  // ").append(fact.note());
    }
  }
}
