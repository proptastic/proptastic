package io.proptastic;

import java.util.Arrays;

/**
 * Strings' order of code points with some left out, drawn by index so a left-out one is never drawn
 * and no shrink lands on one: no filter, and no try discarded. With none left out it draws exactly
 * as {@code strings()} always has, an edge character one time in four (decision 96).
 */
final class CodePoints {
  /** Every code point but the surrogates, as {@code strings()} draws them. */
  static final CodePoints ALL = new CodePoints(new long[0]);

  /** The choices left out, in strings' order, ascending. */
  private final long[] skipped;

  /** The edge characters left in, as choices in this order. */
  private final long[] edges;

  private CodePoints(long[] skipped) {
    this.skipped = skipped;
    this.edges =
        Arrays.stream(StringDomain.EDGE_CHOICES)
            .filter(choice -> Arrays.binarySearch(skipped, choice) < 0)
            .map(choice -> indexOf(skipped, choice))
            .toArray();
  }

  /** This order without {@code points} as well. */
  CodePoints without(int... points) {
    var out =
        java.util.stream.LongStream.concat(
                Arrays.stream(skipped),
                Arrays.stream(points).mapToLong(point -> StringDomain.choiceOf(point)))
            .distinct()
            .sorted()
            .toArray();
    return new CodePoints(out);
  }

  /** A code point of this order; at random, an edge character one time in four. */
  int draw(Source source) {
    long index =
        source.choice(StringDomain.CODE_POINTS - 1L - skipped.length, edges, StringDomain.EDGE);
    return StringDomain.pointAt((int) choiceAt(skipped, index));
  }

  /** The choice in strings' order at {@code index} of the order without {@code skipped}. */
  private static long choiceAt(long[] skipped, long index) {
    long choice = index;
    for (long left : skipped) {
      if (left > choice) {
        break;
      }
      choice++;
    }
    return choice;
  }

  /** The index in the order without {@code skipped} of {@code choice}, one not left out. */
  private static long indexOf(long[] skipped, long choice) {
    long before = 0;
    for (long left : skipped) {
      if (left < choice) {
        before++;
      }
    }
    return choice - before;
  }
}
