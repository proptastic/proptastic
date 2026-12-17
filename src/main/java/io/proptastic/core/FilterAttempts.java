package io.proptastic.core;

import java.util.EnumSet;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * A filter's attempts, as a shrinker sees them in the draws' spans: each value a filter drew, kept
 * or not, the last the one it kept (decision 183). A lowered choice a filter rejects draws the
 * filter's next attempt from the choices after it, so a candidate can carry the values above it
 * there, and one run finds the least value at or above it the filter keeps.
 */
final class FilterAttempts {
  /**
   * How many values above a lowered choice the attempts ahead try: a filter draws 100 times before
   * it gives up, so with the lowered one, all of them.
   */
  static final int AHEAD = 99;

  private static final Set<Spans.Label> ATTEMPTS = EnumSet.of(Spans.Label.ATTEMPT);

  private FilterAttempts() {}

  /**
   * A candidate with the attempts ahead: the lowered attempt, from {@code from} up to {@code end},
   * then {@code copies} more of it, the lowered choice at {@code at} one higher in each.
   */
  @SuppressWarnings("ArrayRecordComponent") // never compared or hashed, only run
  record Ahead(long[] values, long[] bounds, int at, int from, int end, int copies) {
    /** The lowered value, the first attempt's. */
    long lowered() {
      return values[at];
    }

    /**
     * Which attempt the filter kept, as {@code drawn} says: 0 for the lowered one, {@code n} for
     * the {@code n}th ahead, and -1 for none of them.
     */
    int kept(TypedChoices drawn) {
      var spans = drawn.spans();
      int attempt = spans.innermost(at, ATTEMPTS);
      if (attempt == -1) {
        return -1;
      }
      int last = last(spans, attempt);
      if (last == attempt) {
        return 0;
      }
      int length = end - from;
      // after the lowered attempt, as the filter drew the last later
      int place = spans.from(last) - end;
      return place % length == 0 && place / length < copies ? place / length + 1 : -1;
    }

    /**
     * Whether {@code drawn} drew past the {@code kept}th attempt, reading those after as its own.
     */
    boolean readPast(TypedChoices drawn, int kept) {
      return drawn.size() > end + kept * (end - from);
    }
  }

  /**
   * The best's choices with the one at {@code at} lowered to {@code value}, and the filter's
   * attempt that holds it drawn again after it, the choice one higher each time, up to {@link
   * #AHEAD} times and below the best's; null where no filter's attempt holds it, or no value fits
   * between.
   */
  static @Nullable Ahead ahead(TypedChoices best, int at, long value) {
    var spans = best.spans();
    int attempt = spans.innermost(at, ATTEMPTS);
    int copies = attempt == -1 ? 0 : copies(value, best.values()[at]);
    if (copies == 0) {
      return null;
    }
    int from = spans.from(attempt);
    int end = Math.min(spans.to(attempt), best.size());
    int length = end - from;
    var values = spliced(best.values(), end, copies * length);
    var bounds = spliced(best.bounds(), end, copies * length);
    values[at] = value;
    for (int copy = 1; copy <= copies; copy++) {
      int place = end + (copy - 1) * length;
      System.arraycopy(values, from, values, place, length);
      System.arraycopy(bounds, from, bounds, place, length);
      values[place + at - from] = value + copy;
    }
    return new Ahead(values, bounds, at, from, end, copies);
  }

  /** How many values above {@code value} and below {@code below} the attempts ahead try. */
  private static int copies(long value, long below) {
    int copies = 0;
    while (copies < AHEAD && Long.compareUnsigned(value + copies + 1, below) < 0) {
      copies++;
    }
    return copies;
  }

  /** {@code from} with {@code room} places made at {@code at}, holding 0. */
  private static long[] spliced(long[] from, int at, int room) {
    var out = new long[from.length + room];
    System.arraycopy(from, 0, out, 0, at);
    System.arraycopy(from, at, out, at + room, from.length - at);
    return out;
  }

  /** The last attempt the filter that drew {@code attempt} drew: the one it kept, if any. */
  private static int last(Spans spans, int attempt) {
    int last = attempt;
    for (int span = attempt + 1; span < spans.size(); span++) {
      if (spans.parent(span) == spans.parent(attempt) && spans.label(span) == Spans.Label.ATTEMPT) {
        last = span;
      }
    }
    return last;
  }
}
