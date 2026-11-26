package io.proptastic;

import io.proptastic.core.Choices;

/**
 * Whole numbers in {@code [min, max]} from one choice: choice 0 is the value nearest 0, then they
 * go outwards, the positive one before the negative: 0, 1, -1, 2, -2… So lowering the choice
 * simplifies the number, which is all shrinking needs.
 */
final class Whole {
  private final long origin;
  private final long span;
  private final long near;
  private final boolean upper;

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
  }

  long draw(Choices source) {
    long choice = source.choice(span);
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
