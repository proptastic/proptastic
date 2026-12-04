package io.proptastic;

import io.proptastic.core.TypedChoices;
import java.util.Arrays;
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
    var values = from.values();
    var bounds = from.bounds();
    for (int change = random.nextInt(4); change >= 0; change--) {
      var other = others.isEmpty() ? from : others.get(random.nextInt(others.size()));
      var next = once(random, values, bounds, other);
      values = next.values();
      bounds = next.bounds();
    }
    return TypedChoices.of(values, bounds);
  }

  private static TypedChoices once(
      SplittableRandom random, long[] values, long[] bounds, TypedChoices other) {
    if (values.length == 0) {
      return other;
    }
    return switch (random.nextInt(5)) {
      case 0 -> deleted(random, values, bounds);
      case 1 -> duplicated(random, values, bounds);
      case 2 -> spliced(random, values, bounds, other);
      case 3 -> copied(random, values, bounds, other);
      default -> changedOne(random, values, bounds);
    };
  }

  private static TypedChoices changedOne(SplittableRandom random, long[] values, long[] bounds) {
    var out = values.clone();
    int at = random.nextInt(out.length);
    out[at] = changed(random, out[at], bounds[at]);
    return TypedChoices.of(out, bounds);
  }

  private static TypedChoices deleted(SplittableRandom random, long[] values, long[] bounds) {
    int span = Math.min(values.length, random.nextInt(1, SPAN + 1));
    int at = random.nextInt(values.length - span + 1);
    return TypedChoices.of(without(values, at, span), without(bounds, at, span));
  }

  private static TypedChoices duplicated(SplittableRandom random, long[] values, long[] bounds) {
    int span = Math.min(values.length, random.nextInt(1, SPAN + 1));
    int at = random.nextInt(values.length - span + 1);
    return TypedChoices.of(
        inserted(values, at + span, Arrays.copyOfRange(values, at, at + span)),
        inserted(bounds, at + span, Arrays.copyOfRange(bounds, at, at + span)));
  }

  /** This sequence up to a point, then {@code other}'s from there. */
  private static TypedChoices spliced(
      SplittableRandom random, long[] values, long[] bounds, TypedChoices other) {
    int cut = random.nextInt(values.length + 1);
    var theirs = other.values();
    int from = Math.min(cut, theirs.length);
    return TypedChoices.of(
        concat(Arrays.copyOf(values, cut), Arrays.copyOfRange(theirs, from, theirs.length)),
        concat(
            Arrays.copyOf(bounds, cut), Arrays.copyOfRange(other.bounds(), from, theirs.length)));
  }

  /** A span of {@code other}'s written over this one's at the same place. */
  private static TypedChoices copied(
      SplittableRandom random, long[] values, long[] bounds, TypedChoices other) {
    var theirs = other.values();
    if (theirs.length == 0) {
      return TypedChoices.of(values, bounds);
    }
    int at = random.nextInt(theirs.length);
    int span = Math.min(theirs.length - at, random.nextInt(1, SPAN + 1));
    var out = values.clone();
    var typed = bounds.clone();
    for (int each = 0; each < span && at + each < out.length; each++) {
      out[at + each] = theirs[at + each];
      typed[at + each] = other.bounds()[at + each];
    }
    return TypedChoices.of(out, typed);
  }

  private static long[] without(long[] from, int at, int span) {
    return concat(Arrays.copyOf(from, at), Arrays.copyOfRange(from, at + span, from.length));
  }

  private static long[] inserted(long[] into, int at, long[] values) {
    return concat(
        concat(Arrays.copyOf(into, at), values), Arrays.copyOfRange(into, at, into.length));
  }

  private static long[] concat(long[] first, long[] second) {
    var out = Arrays.copyOf(first, first.length + second.length);
    System.arraycopy(second, 0, out, first.length, second.length);
    return out;
  }
}
