package io.proptastic;

import io.proptastic.core.Plain;

/// One end of a size or a length, inclusive: `atLeast(1)` or `atMost(50)`, as in
/// `lists(integers()).ofSize(atLeast(1), atMost(50))`. Made by [io.proptastic.bounds.Bounds].
public record Bound(boolean lower, int n) {
  /// Refuses a negative size.
  public Bound {
    if (n < 0) {
      throw new IllegalArgumentException("a size can't be negative: " + n);
    }
  }

  /// `[min, max]` from `bounds`, the default `[0, max]` where a bound isn't said. A lower bound
  /// past the default maximum doubles it, so `atLeast(500)` still varies.
  static int[] apply(String word, int max, Bound... bounds) {
    Integer lo = null;
    Integer hi = null;
    for (var bound : bounds) {
      if (bound.lower) {
        lo = bound.n;
      } else {
        hi = bound.n;
      }
    }
    if (lo == null) {
      lo = 0;
    }
    if (hi == null) {
      hi = Math.max(max, (int) Math.min(Integer.MAX_VALUE, 2L * lo));
    }
    if (lo > hi) {
      throw empty(word, bounds, lo, hi);
    }
    return new int[] {lo, hi};
  }

  /// The error for bounds with nothing between them, quoting them as they were written.
  private static IllegalArgumentException empty(String word, Bound[] bounds, int lo, int hi) {
    var written =
        word
            + "("
            + String.join(", ", java.util.Arrays.stream(bounds).map(Bound::toString).toList())
            + ")";
    var noun = word.equals("ofLength") ? "lengths" : "sizes";
    return new IllegalArgumentException(
        Plain.format(
            "proptastic: %s has no %s, because %d is above %d.\nSwap the bounds, or drop one:\n  %s(atLeast(%d), atMost(%d))",
            written, noun, lo, hi, word, hi, lo));
  }

  @Override
  public String toString() {
    return (lower ? "atLeast(" : "atMost(") + n + ")";
  }
}
