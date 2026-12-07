package io.proptastic;

import java.util.Arrays;
import java.util.stream.LongStream;
import org.jspecify.annotations.Nullable;

/**
 * Strings' order of code points with some left out, drawn by index so a left-out one is never drawn
 * and no shrink lands on one: no filter, and no try discarded. With none left out it draws exactly
 * as {@code strings()} always has, an edge character one time in four (decision 96). With the
 * surrogates, {@code .loneSurrogates()}, the 2,048 of them come after every code point, and their
 * ends after every other edge (decision 163).
 */
final class CodePoints {
  /** Every code point but the surrogates, as {@code strings()} draws them. */
  static final CodePoints ALL = new CodePoints(new long[0], false);

  /** Every code point, then the surrogates, as {@code strings().loneSurrogates()} draws them. */
  static final CodePoints WITH_SURROGATES = new CodePoints(new long[0], true);

  /** The choices left out, in strings' order, ascending. */
  private final long[] skipped;

  /** Whether the surrogates come after every code point. */
  private final boolean surrogates;

  /** The edge characters left in, as choices in this order. */
  private final long[] edges;

  private CodePoints(long[] skipped, boolean surrogates) {
    this.skipped = skipped;
    this.surrogates = surrogates;
    this.edges =
        Arrays.stream(edgePoints(surrogates))
            .mapToLong(StringDomain::choiceOf)
            .filter(choice -> Arrays.binarySearch(skipped, choice) < 0)
            .map(choice -> indexOf(skipped, choice))
            .toArray();
  }

  /** The edge characters, in order: strings', then with the surrogates their ends. */
  private static int[] edgePoints(boolean surrogates) {
    if (!surrogates) {
      return StringDomain.EDGES;
    }
    var out =
        Arrays.copyOf(
            StringDomain.EDGES, StringDomain.EDGES.length + StringDomain.SURROGATE_EDGES.length);
    System.arraycopy(
        StringDomain.SURROGATE_EDGES,
        0,
        out,
        StringDomain.EDGES.length,
        StringDomain.SURROGATE_EDGES.length);
    return out;
  }

  /** This order without {@code points} as well. */
  CodePoints without(int... points) {
    var out =
        LongStream.concat(
                Arrays.stream(skipped),
                Arrays.stream(points).mapToLong(point -> StringDomain.choiceOf(point)))
            .distinct()
            .sorted()
            .toArray();
    return new CodePoints(out, surrogates);
  }

  /** The greatest index of this order. */
  private long most() {
    long count = (long) StringDomain.CODE_POINTS + (surrogates ? StringDomain.SURROGATES : 0);
    return count - 1L - skipped.length;
  }

  /** A code point of this order; at random, an edge character one time in four. */
  int draw(Source source) {
    return pointAt(source.choice(most(), edges, StringDomain.EDGE));
  }

  /** A code point of this order, with no lean to the edges: {@link #edges()} says where. */
  int plain(Source source) {
    return pointAt(source.choice(most()));
  }

  /** The edge characters left in, in order. */
  int[] edges() {
    return Arrays.stream(edges).mapToInt(this::pointAt).toArray();
  }

  /** The index {@code point} is drawn from in this order; -1 if it's left out or not in it. */
  long index(int point) {
    if (!surrogates && point >= Character.MIN_SURROGATE && point <= Character.MAX_SURROGATE) {
      return -1;
    }
    long choice = StringDomain.choiceOf(point);
    return Arrays.binarySearch(skipped, choice) >= 0 ? -1 : indexOf(skipped, choice);
  }

  /**
   * The choices a string's plain draws take for {@code points} from its {@code length}th character
   * on, with the flags for one more between them once its {@code min} is reached; null if one isn't
   * in this order.
   */
  long @Nullable [] choices(int[] points, int length, int min) {
    var choices = new long[points.length * 2];
    int at = 0;
    for (int index = 0; index < points.length; index++) {
      long choice = index(points[index]);
      if (choice < 0) {
        return null;
      }
      if (index > 0 && length + index >= min) {
        choices[at++] = 1;
      }
      choices[at++] = choice;
    }
    return Arrays.copyOf(choices, at);
  }

  private int pointAt(long index) {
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
