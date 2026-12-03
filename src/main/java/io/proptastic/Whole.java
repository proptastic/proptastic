package io.proptastic;

/**
 * Whole numbers in {@code [min, max]} from one choice: choice 0 is the value nearest 0, then they
 * go outwards, the positive one before the negative: 0, 1, -1, 2, -2… So lowering the choice
 * simplifies the number, which is all shrinking needs.
 *
 * <p>At random, both ends are drawn often, where bugs live: the far end from 0 as every choice's
 * largest is, and the near end as often, so {@code integers()} draws {@code Integer.MAX_VALUE}
 * about as often as {@code Integer.MIN_VALUE}.
 */
final class Whole {
  private final long origin;
  private final long span;
  private final long near;
  private final boolean upper;

  /** The near end's choice, when it isn't {@code origin}: drawn as often as the far end. */
  private final long[] nearEnd;

  /** How often the near end is drawn: as often as any choice is its largest. */
  private static final double NEAR_END = 1.0 / 16;

  Whole(long min, long max) {
    if (min > max) {
      throw new RangeDomain.Empty(min, max);
    }
    origin = Math.max(min, Math.min(0, max));
    long up = max - origin;
    long down = origin - min;
    span = up + down;
    // up and down are unsigned: from 0, down to Long.MIN_VALUE is 2^63
    near = Long.compareUnsigned(up, down) < 0 ? up : down;
    upper = Long.compareUnsigned(up, down) > 0;
    // origin + k is choice 2k - 1 and origin - k is 2k, so the near end is the last of the pairs
    nearEnd = near == 0 ? new long[0] : new long[] {upper ? 2 * near : 2 * near - 1};
  }

  long draw(Source source) {
    return at(source.choice(span, nearEnd, NEAR_END));
  }

  /**
   * A number drawn evenly from the range at random, in the same order, so shrinking still goes
   * toward the origin: for a domain whose edges are its own, such as a date's calendar, where
   * leaning to the origin would crowd the draws around it.
   */
  long evenly(Source source) {
    return at(source.even(span));
  }

  private long at(long choice) {
    if (Long.compareUnsigned(choice, 2 * near) <= 0) {
      if (choice == 0) {
        return origin;
      }
      return (choice & 1) == 1 ? origin + (choice >>> 1) + 1 : origin - (choice >>> 1);
    }
    long rest = choice - 2 * near;
    return upper ? origin + near + rest : origin - near - rest;
  }
}
