package io.proptastic;

import java.util.Arrays;
import java.util.Objects;
import java.util.stream.IntStream;

/// What code rewritten for coverage calls at each comparison: each does what the code's own
/// comparison did, and while a search runs, keeps what the first comparisons of an input compared
/// with, which the search reads after each input and tries as values: the magic number or string a
/// branch waits for. A comparison with a constant keeps the constant alone, as the input's own side
/// changes from one input to the next; one of two values the code computed keeps both. A comparison
/// whose two sides are equal keeps nothing, as it waits for nothing. Off a search, nothing is kept.
///
/// Code under test may compare on several threads at once. Each reads its place in a table once and
/// checks that same place, so two may write one place and lose a comparison, but none writes past
/// the table, which would throw inside the code under test. A lock or an atomic would cost every
/// comparison of every search for a hint the next input gives again.
@Internal
public final class Compares {
  /// How many comparisons one input keeps of each kind, numbers and strings: its first.
  static final int TABLE = 64;

  private static volatile boolean keeping;

  /// Each comparison of numbers in its place, both sides or a constant alone, and how many it kept.
  private static final long[] NUMBERS = new long[TABLE * 2];

  private static final int[] SIDES = new int[TABLE];
  private static final String[] TEXTS = new String[TABLE];
  private static int compared;
  private static int texts;

  private Compares() {}

  /// In place of a branch on two ints: `Integer.compare`, whose sign the branch reads.
  public static int icmp(int left, int right) {
    if (keeping && left != right) {
      both(left, right);
    }
    return Integer.compare(left, right);
  }

  /// [#icmp], where the code compares with a constant, `constant`: kept alone.
  public static int icmpConstant(int left, int constant) {
    if (keeping && left != constant) {
      constant(constant);
    }
    return Integer.compare(left, constant);
  }

  /// In place of `lcmp`.
  public static int lcmp(long left, long right) {
    if (keeping && left != right) {
      both(left, right);
    }
    return Long.compare(left, right);
  }

  /// [#lcmp], where the code compares with a constant, `constant`: kept alone.
  public static int lcmpConstant(long left, long constant) {
    if (keeping && left != constant) {
      constant(constant);
    }
    return Long.compare(left, constant);
  }

  /// In place of `text.equals(other)`.
  public static boolean equals(String text, Object other) {
    if (keeping && other instanceof String said && !said.equals(text)) {
      int at = texts;
      if (at < TABLE) {
        TEXTS[at] = said;
        texts = at + 1;
      }
    }
    return text.equals(other);
  }

  private static void both(long left, long right) {
    int at = compared;
    if (at < TABLE) {
      NUMBERS[at * 2] = left;
      NUMBERS[at * 2 + 1] = right;
      SIDES[at] = 2;
      compared = at + 1;
    }
  }

  private static void constant(long constant) {
    int at = compared;
    if (at < TABLE) {
      NUMBERS[at * 2] = constant;
      SIDES[at] = 1;
      compared = at + 1;
    }
  }

  /// Keeps comparisons from now, forgetting any kept before: a search runs.
  static void keep(boolean on) {
    Arrays.fill(SIDES, 0);
    Arrays.fill(TEXTS, null);
    compared = 0;
    texts = 0;
    keeping = on;
  }

  /// The numbers compared with since the last [#keep], in the order they were compared.
  static long[] numbers() {
    return IntStream.range(0, TABLE * 2)
        .filter(side -> side % 2 < SIDES[side / 2])
        .mapToLong(side -> NUMBERS[side])
        .toArray();
  }

  /// The strings compared with since the last [#keep].
  static String[] texts() {
    return Arrays.stream(TEXTS).filter(Objects::nonNull).toArray(String[]::new);
  }
}
