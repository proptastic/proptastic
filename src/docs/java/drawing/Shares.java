package drawing;

/**
 * Counts as percentages to a tenth that add up to 100.0: each count's share rounded down, then the
 * tenths left over given to the largest remainders, the earlier row first of two as large. So no
 * row is off by more than a tenth, and a table never reads 99.9% or 100.1%.
 */
final class Shares {
  private Shares() {}

  /** Each of {@code counts}, out of {@code total}, in tenths of a percent: 1,000 in all. */
  static int[] tenths(long[] counts, long total) {
    var tenths = new int[counts.length];
    var remainders = new long[counts.length];
    int given = 0;
    for (int at = 0; at < counts.length; at++) {
      tenths[at] = (int) (counts[at] * 1_000 / total);
      remainders[at] = counts[at] * 1_000 % total;
      given += tenths[at];
    }
    for (; given < 1_000; given++) {
      int largest = 0;
      for (int at = 1; at < counts.length; at++) {
        if (remainders[at] > remainders[largest]) {
          largest = at;
        }
      }
      tenths[largest]++;
      remainders[largest] = -1;
    }
    return tenths;
  }
}
