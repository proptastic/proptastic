package io.proptastic;

/// The coverage map code rewritten for fuzz bumps: `hit(id)` at each probe the agent added. A pair
/// of probes in a row, an edge, is one of 65,536 counters, as AFL counts edges; a counter saturates
/// rather than wraps, so a hit count's bucket stays true. Off a search, the counts are kept and
/// never read. This is the coverage side's one interface, beside [Points].
@Internal
public final class Probes {
  /// How many counters: an edge's place is its two probes' ids, mixed, modulo this.
  static final int SIZE = 1 << 16;

  /// How many places the probes passed are kept in, so few share one that a search's count of
  /// branches is out by about 1 in 500 for 4,000 of them, and never above the probes there are.
  private static final int PLACES = 1 << 20;

  private static final byte[] COUNTS = new byte[SIZE];
  private static final boolean[] PASSED = new boolean[PLACES];
  private static int passed;
  private static int previous;

  private Probes() {}

  /// A probe passed: counts the edge from the last probe to this one.
  public static void hit(int id) {
    int edge = (id ^ previous) & (SIZE - 1);
    if (COUNTS[edge] != -1) {
      COUNTS[edge]++;
    }
    previous = id >>> 1;
    int place = id & (PLACES - 1);
    if (!PASSED[place]) {
      PASSED[place] = true;
      passed++;
    }
  }

  /// Forgets which probes were passed, as a search starts.
  static void restart() {
    java.util.Arrays.fill(PASSED, false);
    passed = 0;
  }

  /// How many probes were passed since the last [#restart], each once however it was come to: the
  /// branches reached, of those [#added]. Edges aren't, as one probe ends an edge from each before
  /// it, so there are more of them than probes.
  static int passed() {
    return passed;
  }

  /// Forgets every count, before an input runs.
  static void clear() {
    java.util.Arrays.fill(COUNTS, (byte) 0);
    previous = 0;
  }

  /// The counts since the last [#clear], each from 0 to 255.
  static int[] counts() {
    var out = new int[SIZE];
    for (int edge = 0; edge < SIZE; edge++) {
      out[edge] = COUNTS[edge] & 0xff;
    }
    return out;
  }

  /// The live counts, for fuzz to read after each input without copying them.
  static byte[] live() {
    return COUNTS;
  }

  /// How many probes the agent has added so far in this JVM: none without it.
  static long added() {
    return Long.getLong("proptastic.probes", 0);
  }
}
