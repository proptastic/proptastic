package io.proptastic;

import java.util.Arrays;
import java.util.Objects;

/**
 * What code rewritten for coverage calls at each comparison (decision 71): each does what the
 * code's own comparison did, and while a search runs, keeps what the first comparisons of an input
 * compared with, which the search reads after each input and tries as values: the magic number or
 * string a branch waits for. A comparison with a constant keeps the constant alone, as the input's
 * own side changes from one input to the next; one of two values the code computed keeps both. A
 * comparison whose two sides are equal keeps nothing, as it waits for nothing. Off a search,
 * nothing is kept.
 */
@Internal
public final class Compares {
  /** How many comparisons one input keeps of each kind, numbers and strings: its first. */
  static final int TABLE = 64;

  private static volatile boolean keeping;
  private static final long[] NUMBERS = new long[TABLE * 2];
  private static final String[] TEXTS = new String[TABLE];
  private static int numbers;
  private static int compared;
  private static int texts;

  private Compares() {}

  /** In place of a branch on two ints: {@code Integer.compare}, whose sign the branch reads. */
  public static int icmp(int left, int right) {
    if (keeping && left != right) {
      both(left, right);
    }
    return Integer.compare(left, right);
  }

  /** {@link #icmp}, where the code compares with a constant, {@code constant}: kept alone. */
  public static int icmpConstant(int left, int constant) {
    if (keeping && left != constant) {
      constant(constant);
    }
    return Integer.compare(left, constant);
  }

  /** In place of {@code lcmp}. */
  public static int lcmp(long left, long right) {
    if (keeping && left != right) {
      both(left, right);
    }
    return Long.compare(left, right);
  }

  /** {@link #lcmp}, where the code compares with a constant, {@code constant}: kept alone. */
  public static int lcmpConstant(long left, long constant) {
    if (keeping && left != constant) {
      constant(constant);
    }
    return Long.compare(left, constant);
  }

  /** In place of {@code text.equals(other)}. */
  public static boolean equals(String text, Object other) {
    if (keeping && texts < TABLE && other instanceof String said && !said.equals(text)) {
      TEXTS[texts++] = said;
    }
    return text.equals(other);
  }

  private static void both(long left, long right) {
    if (compared++ < TABLE) {
      NUMBERS[numbers++] = left;
      NUMBERS[numbers++] = right;
    }
  }

  private static void constant(long constant) {
    if (compared++ < TABLE) {
      NUMBERS[numbers++] = constant;
    }
  }

  /** Keeps comparisons from now, forgetting any kept before: a search runs. */
  static void keep(boolean on) {
    Arrays.fill(NUMBERS, 0);
    Arrays.fill(TEXTS, null);
    numbers = 0;
    compared = 0;
    texts = 0;
    keeping = on;
  }

  /** The numbers compared with since the last {@link #keep}, in the order they were compared. */
  static long[] numbers() {
    return Arrays.copyOf(NUMBERS, numbers);
  }

  /** The strings compared with since the last {@link #keep}. */
  static String[] texts() {
    return Arrays.stream(TEXTS).filter(Objects::nonNull).toArray(String[]::new);
  }
}
