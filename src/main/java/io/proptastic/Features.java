package io.proptastic;

/**
 * What a search has reached (decision 69): for each edge of the coverage map, which of eight
 * buckets its hit count has fallen in, 1, 2, 3, 4 to 7, 8 to 15, 16 to 31, 32 to 127 and 128 or
 * more, as AFL buckets them. An input that reaches an edge, or an edge's bucket, no input before it
 * did is worth keeping.
 */
final class Features {
  private final byte[] seen = new byte[Probes.SIZE];
  private int count;
  private int edges;

  /** Adds what {@code counts} reached; whether any of it is new. */
  boolean add(byte[] counts) {
    boolean added = false;
    for (int edge = 0; edge < counts.length; edge++) {
      int hits = counts[edge] & 0xff;
      if (hits != 0) {
        int bit = 1 << bucket(hits);
        if ((seen[edge] & bit) == 0) {
          edges += seen[edge] == 0 ? 1 : 0;
          seen[edge] |= (byte) bit;
          count++;
          added = true;
        }
      }
    }
    return added;
  }

  /** The bucket a hit count falls in, 0 for one hit to 7 for 128 or more. */
  static int bucket(int hits) {
    if (hits <= 3) {
      return hits - 1;
    }
    if (hits < 32) {
      return 31 - Integer.numberOfLeadingZeros(hits) + 1;
    }
    return hits < 128 ? 6 : 7;
  }

  /** How many features, an edge at a bucket, have been reached. */
  int count() {
    return count;
  }

  /** How many edges have been reached. */
  int edges() {
    return edges;
  }
}
