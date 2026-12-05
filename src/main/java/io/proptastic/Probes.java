package io.proptastic;

/**
 * The coverage map code rewritten for fuzz bumps (decision 66): {@code hit(id)} at each probe the
 * agent added. A pair of probes in a row, an edge, is one of 65,536 counters, as AFL counts edges;
 * a counter saturates rather than wraps, so a hit count's bucket stays true. Off a search, the
 * counts are kept and never read. This is the coverage side's one interface, beside {@link Points}.
 */
@Internal
public final class Probes {
  /** How many counters: an edge's place is its two probes' ids, mixed, modulo this. */
  static final int SIZE = 1 << 16;

  private static final byte[] COUNTS = new byte[SIZE];
  private static int previous;

  private Probes() {}

  /** A probe passed: counts the edge from the last probe to this one. */
  public static void hit(int id) {
    int edge = (id ^ previous) & (SIZE - 1);
    if (COUNTS[edge] != -1) {
      COUNTS[edge]++;
    }
    previous = id >>> 1;
  }

  /** Forgets every count, before an input runs. */
  static void clear() {
    java.util.Arrays.fill(COUNTS, (byte) 0);
    previous = 0;
  }

  /** The counts since the last {@link #clear}, each from 0 to 255. */
  static int[] counts() {
    var out = new int[SIZE];
    for (int edge = 0; edge < SIZE; edge++) {
      out[edge] = COUNTS[edge] & 0xff;
    }
    return out;
  }

  /** The live counts, for fuzz to read after each input without copying them. */
  static byte[] live() {
    return COUNTS;
  }

  /** How many probes the agent has added so far in this JVM: none without it. */
  static long added() {
    return Long.getLong("proptastic.probes", 0);
  }
}
