package io.proptastic;

/** The coverage map, for the agent's tests: the library keeps it to itself. */
public final class CoverageAccess {
  private CoverageAccess() {}

  public static void clear() {
    Probes.clear();
    Probes.restart();
  }

  /** How many probes were passed since the last clear, each once: the branches reached. */
  public static int passed() {
    return Probes.passed();
  }

  /** The edges counted since the last clear, by their place in the map. */
  public static java.util.Set<Integer> edges() {
    var counts = Probes.counts();
    var edges = new java.util.TreeSet<Integer>();
    for (int edge = 0; edge < counts.length; edge++) {
      if (counts[edge] > 0) {
        edges.add(edge);
      }
    }
    return edges;
  }

  public static long added() {
    return Probes.added();
  }
}
