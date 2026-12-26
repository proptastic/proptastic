package io.proptastic;

import java.util.Arrays;
import java.util.function.Predicate;
import java.util.stream.LongStream;
import org.jspecify.annotations.Nullable;

/// What would have taken a stuck shrink further: the least change to the choices it stopped at, of
/// a few kinds, that still fails and is simpler. It names the gap; the shrinker isn't told.
final class EvalMoves {
  /// The most candidates tried before giving up on a shrink, as a long input has very many.
  private static final int MOST = 60_000;

  /// A kind of change, and the choices after it.
  // Printed, never compared.
  @SuppressWarnings("ArrayRecordComponent")
  record Closer(String kind, long[] choices) {
    static final Closer NONE = new Closer("none found", new long[0]);

    @Override
    public String toString() {
      return kind + "\t" + Arrays.toString(choices);
    }
  }

  /// How many of the lowest values a choice is changed to, and how far to each side of its own.
  private record Reach(long lowest, long near) {
    static final Reach NEAR = new Reach(4, 2);
    static final Reach FEW = new Reach(2, 0);

    /// The other values `value` is changed to, the lowest first.
    long[] others(long value) {
      var around = LongStream.rangeClosed(Math.max(0, value - near), value + near);
      return LongStream.concat(LongStream.rangeClosed(0, lowest), around)
          .filter(other -> other != value)
          .sorted()
          .distinct()
          .toArray();
    }
  }

  /// Gives each candidate of a kind to `see`, until it says to stop: whether it did.
  private interface Kind {
    boolean each(Predicate<long[]> see);
  }

  private final long[] values;
  private final Predicate<long[]> fails;
  private int tried;
  private long @Nullable [] found;

  private EvalMoves(long[] values, Predicate<long[]> fails) {
    this.values = values;
    this.fails = fails;
  }

  /// The first change to `values` that `fails`, which also asks that it be simpler: from the kinds
  /// that touch the fewest places to those that touch the most.
  static Closer closer(long[] values, Predicate<long[]> fails) {
    return new EvalMoves(values, fails).closer();
  }

  private Closer closer() {
    if (finds(see -> changed(values, 1, Reach.NEAR, see))) {
      return named("one changed");
    }
    if (finds(this::deleted)) {
      return named("a run deleted");
    }
    if (finds(this::equalsChanged)) {
      return named("equals changed together");
    }
    if (finds(see -> changed(values, 2, Reach.NEAR, see))) {
      return named("two changed");
    }
    if (finds(see -> deleted(left -> changed(left, 1, Reach.NEAR, see)))) {
      return named("a run deleted, one changed");
    }
    if (finds(see -> changed(values, 3, Reach.FEW, see))) {
      return named("three changed");
    }
    if (finds(see -> deleted(left -> changed(left, 2, Reach.FEW, see)))) {
      return named("a run deleted, two changed");
    }
    return Closer.NONE;
  }

  private Closer named(String kind) {
    return found == null ? Closer.NONE : new Closer(kind, found);
  }

  /// Whether a candidate of `kind` fails, among as many as are left to try.
  private boolean finds(Kind kind) {
    kind.each(this::stopsAt);
    return found != null;
  }

  private boolean stopsAt(long[] candidate) {
    if (tried == MOST) {
      return true;
    }
    tried++;
    if (fails.test(candidate)) {
      found = candidate.clone();
    }
    return found != null;
  }

  /// `from` with each `count` of its places changed, to each value in `reach`.
  private static boolean changed(long[] from, int count, Reach reach, Predicate<long[]> see) {
    return new Changes(reach, see).each(from.clone(), 0, count);
  }

  private record Changes(Reach reach, Predicate<long[]> see) {
    /// Changes `count` places of `now` from `first` on, each put back after.
    boolean each(long[] now, int first, int count) {
      if (count == 0) {
        return see.test(now);
      }
      for (int at = first; at < now.length; at++) {
        long value = now[at];
        for (long other : reach.others(value)) {
          now[at] = other;
          if (each(now, at + 1, count - 1)) {
            return true;
          }
        }
        now[at] = value;
      }
      return false;
    }
  }

  /// The choices with each value that is in several places lowered in all of them.
  private boolean equalsChanged(Predicate<long[]> see) {
    for (long value : Arrays.stream(values).sorted().distinct().toArray()) {
      for (long other : Reach.NEAR.others(value)) {
        var lowered = Arrays.stream(values).map(one -> one == value ? other : one).toArray();
        if (other < value && see.test(lowered)) {
          return true;
        }
      }
    }
    return false;
  }

  /// The choices with each run of them deleted, the longest first.
  private boolean deleted(Predicate<long[]> see) {
    for (int length = values.length; length > 0; length--) {
      for (int at = 0; at <= values.length - length; at++) {
        var left = new long[values.length - length];
        System.arraycopy(values, 0, left, 0, at);
        System.arraycopy(values, at + length, left, at, left.length - at);
        if (see.test(left)) {
          return true;
        }
      }
    }
    return false;
  }
}
