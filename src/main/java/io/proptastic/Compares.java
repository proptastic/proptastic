package io.proptastic;

import java.util.Arrays;
import java.util.Objects;

/**
 * What code rewritten for coverage calls at each comparison (decision 71): each does what the
 * code's own comparison did, and while a search runs, keeps both sides in a small table of recent
 * comparisons, which the search reads after each input and tries as values: the magic number or
 * string a branch waits for. Off a search, nothing is kept.
 */
@Internal
public final class Compares {
  /** How many recent comparisons one input keeps. */
  static final int TABLE = 64;

  private static volatile boolean keeping;
  private static final long[] NUMBERS = new long[TABLE * 2];
  private static final String[] TEXTS = new String[TABLE];
  private static int numbers;
  private static int texts;

  private Compares() {}

  /** In place of a branch on two ints: {@code Integer.compare}, whose sign the branch reads. */
  public static int icmp(int left, int right) {
    if (keeping) {
      number(left, right);
    }
    return Integer.compare(left, right);
  }

  /** In place of {@code lcmp}. */
  public static int lcmp(long left, long right) {
    if (keeping) {
      number(left, right);
    }
    return Long.compare(left, right);
  }

  /** In place of {@code text.equals(other)}. */
  public static boolean equals(String text, Object other) {
    if (keeping && other instanceof String said && !said.equals(text)) {
      TEXTS[texts++ % TABLE] = said;
    }
    return text.equals(other);
  }

  private static void number(long left, long right) {
    if (left != right) {
      NUMBERS[numbers++ % (TABLE * 2)] = left;
      NUMBERS[numbers++ % (TABLE * 2)] = right;
    }
  }

  /** Keeps comparisons from now, forgetting any kept before: a search runs. */
  static void keep(boolean on) {
    Arrays.fill(NUMBERS, 0);
    Arrays.fill(TEXTS, null);
    numbers = 0;
    texts = 0;
    keeping = on;
  }

  /** The numbers compared since the last {@link #keep}, each pair's sides. */
  static long[] numbers() {
    return Arrays.copyOf(NUMBERS, Math.min(numbers, NUMBERS.length));
  }

  /** The strings compared with since the last {@link #keep}. */
  static String[] texts() {
    return Arrays.stream(TEXTS).filter(Objects::nonNull).toArray(String[]::new);
  }
}
