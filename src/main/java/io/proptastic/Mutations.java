package io.proptastic;

import io.proptastic.core.TypedChoices;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Changes to a choice sequence, for {@code target}'s climb and fuzz's search: each makes a sequence
 * any domain can replay, as a replay clamps a choice to its bound and reads 0 past the end.
 */
final class Mutations {
  private Mutations() {}

  /** The longest span deleted, duplicated or copied: an element of a few choices goes whole. */
  private static final int SPAN = 8;

  /**
   * {@code value} changed within {@code [0, bound]}, unsigned: one up or down, a step of up to 16
   * either way, doubled, halved, to its bound or to 0, or anywhere: a choice's bound is where a
   * size or a number is largest, often where a score is.
   */
  static long changed(SplittableRandom random, long value, long bound) {
    long moved =
        switch (random.nextInt(8)) {
          case 0 -> value + 1;
          case 1 -> value - 1;
          case 2 -> value + random.nextInt(1, 17);
          case 3 -> value - random.nextInt(1, 17);
          case 4 -> value * 2;
          case 5 -> value / 2;
          case 6 -> bound;
          default -> 0;
        };
    boolean anywhere = random.nextInt(8) == 0;
    if (bound == 0) {
      return 0;
    }
    if (anywhere) {
      return anywhere(random, bound);
    }
    boolean under = moved < 0 && value >= 0 && moved < value;
    if (under) {
      return 0;
    }
    return Long.compareUnsigned(moved, bound) > 0 ? bound : moved;
  }

  /** A value drawn evenly from {@code [0, bound]}, unsigned, up to a long's every value. */
  static long anywhere(SplittableRandom random, long bound) {
    if (bound >= 0 && bound < Long.MAX_VALUE) {
      return random.nextLong(bound + 1);
    }
    // a bound of 2^63 - 1 or more: a draw past it is drawn again, at most one in two
    long drawn = random.nextLong();
    while (Long.compareUnsigned(drawn, bound) > 0) {
      drawn = random.nextLong();
    }
    return drawn;
  }

  /**
   * {@code from} with one to four changes: a choice changed, a span deleted or duplicated, or, with
   * {@code others} to take from, spliced with one or a span copied from one.
   */
  static TypedChoices mutated(
      SplittableRandom random, TypedChoices from, List<TypedChoices> others) {
    var next = from;
    for (int change = random.nextInt(4); change >= 0; change--) {
      var other = others.isEmpty() ? from : others.get(random.nextInt(others.size()));
      next = once(random, next, other);
    }
    // each choice keeps how its domain turns a value into it, for the dictionary, but no other form
    return next.slice(0, next.size());
  }

  private static TypedChoices once(SplittableRandom random, TypedChoices from, TypedChoices other) {
    if (from.size() == 0) {
      return other;
    }
    return switch (random.nextInt(5)) {
      case 0 -> deleted(random, from);
      case 1 -> duplicated(random, from);
      case 2 -> spliced(random, from, other);
      case 3 -> copied(random, from, other);
      default -> changedOne(random, from);
    };
  }

  private static TypedChoices changedOne(SplittableRandom random, TypedChoices from) {
    int at = random.nextInt(from.size());
    return from.with(at, changed(random, from.value(at), from.bound(at)));
  }

  private static TypedChoices deleted(SplittableRandom random, TypedChoices from) {
    int span = Math.min(from.size(), random.nextInt(1, SPAN + 1));
    int at = random.nextInt(from.size() - span + 1);
    return TypedChoices.joined(from.slice(0, at), from.slice(at + span, from.size()));
  }

  private static TypedChoices duplicated(SplittableRandom random, TypedChoices from) {
    int span = Math.min(from.size(), random.nextInt(1, SPAN + 1));
    int at = random.nextInt(from.size() - span + 1);
    return TypedChoices.joined(
        from.slice(0, at + span), from.slice(at, at + span), from.slice(at + span, from.size()));
  }

  /** This sequence up to a point, then {@code other}'s from there. */
  private static TypedChoices spliced(
      SplittableRandom random, TypedChoices from, TypedChoices other) {
    int cut = random.nextInt(from.size() + 1);
    int theirs = Math.min(cut, other.size());
    return TypedChoices.joined(from.slice(0, cut), other.slice(theirs, other.size()));
  }

  /** A span of {@code other}'s written over this one's at the same place. */
  private static TypedChoices copied(
      SplittableRandom random, TypedChoices from, TypedChoices other) {
    if (other.size() == 0) {
      return from;
    }
    int at = random.nextInt(other.size());
    int span = Math.min(other.size() - at, random.nextInt(1, SPAN + 1));
    if (at >= from.size()) {
      return from;
    }
    int end = Math.min(at + span, from.size());
    return TypedChoices.joined(
        from.slice(0, at), other.slice(at, end), from.slice(end, from.size()));
  }
}
