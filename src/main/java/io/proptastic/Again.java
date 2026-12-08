package io.proptastic;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * One of a law's three draws, {@code a}, {@code b} or {@code c}: drawn from its domain; or, one try
 * in 4, drawn again from what the draw before it took, a separate value equal to it if its type's
 * {@code equals} is any good; or, one try in 4, drawn near it. Some laws break only on equal values
 * that aren't the same object, and others on nearly equal ones, which two independent draws seldom
 * give (decisions 150, 151 and 171).
 *
 * <p>A near draw takes a hint. Half the time, by the hint's bit 61, the value before is replayed
 * with the hint, and the first leaf domain that has a neighbour of its own takes it: a string with
 * one letter's case swapped, the next double along. Otherwise, or where no leaf takes it, one of
 * the value before's choices, picked at random, moves up or down by a power of two no wider than
 * its bound. Shrinking lowers the flags to draw the value on its own again, and a near draw's
 * choices toward the smallest move.
 */
final class Again<T> extends Domain<T> {
  /** How often a draw is drawn again from the one before's choices. */
  static final double SAME = 1.0 / 4;

  /** How often a draw is drawn near the one before, of all tries. */
  static final double NEAR = 1.0 / 4;

  /** The hint's bit that, clear, asks the domain for a neighbour of its own. */
  private static final int ASK = 61;

  /** The widest step a nudge takes: 2 to this power. */
  private static final int WIDEST = 62;

  private final Domain<T> domain;

  /** The draw before, whose value this one can draw again, or near; none for the first. */
  private final @Nullable Again<T> before;

  Again(Domain<T> domain, @Nullable Again<T> before) {
    this.domain = domain;
    this.before = before;
  }

  @Override
  T drawFrom(Source source) {
    if (before != null && source.flag(SAME)) {
      var from = Objects.requireNonNull(source.remembered(before));
      source.remember(this, from);
      return source.again(domain, from);
    }
    if (before != null && source.flag(NEAR / (1 - SAME))) {
      return near(source, Objects.requireNonNull(source.remembered(before)));
    }
    int mark = source.mark();
    var value = domain.drawFrom(source);
    source.remember(this, new Source.Drawn(source.since(mark), Source.Drawn.NO_HINTS));
    return value;
  }

  /** A value near the one {@code from} draws: the domain's own neighbour, or a choice moved. */
  private T near(Source source, Source.Drawn from) {
    long hint = source.even(Long.MAX_VALUE);
    if ((hint >>> ASK & 1) == 0) {
      var asked = from.hinted(hint);
      var replay = Source.replaying(asked);
      var value = domain.drawFrom(replay);
      if (replay.tookEveryHint()) {
        source.remember(this, asked);
        return value;
      }
    }
    var nudged = nudged(source, from);
    source.remember(this, nudged);
    return source.again(domain, nudged);
  }

  /** {@code from} with one of its choices, picked at random, moved up or down by 2^k. */
  static Source.Drawn nudged(Source source, Source.Drawn from) {
    int count = from.choices().size();
    if (count == 0) {
      return from;
    }
    var index = (int) source.even(count - 1L);
    boolean up = source.flag(0.5);
    long bound = from.choices().bound(index);
    int width = Math.min(Math.max(63 - Long.numberOfLeadingZeros(bound), 0), WIDEST);
    long step = 1L << source.even(width);
    long value = from.choices().value(index);
    return from.moved(index, up ? raised(value, step, bound) : lowered(value, step));
  }

  /** {@code value} raised by {@code step}, but never past {@code bound}, all unsigned. */
  private static long raised(long value, long step, long bound) {
    long room = bound - value;
    // room past Long.MAX_VALUE is more than any step, which is 2^62 at most
    return value + (room < 0 ? step : Math.min(step, room));
  }

  /** {@code value} lowered by {@code step}, but never past 0, both unsigned. */
  private static long lowered(long value, long step) {
    // value past Long.MAX_VALUE is more than any step, which is 2^62 at most
    return value < 0 ? value - step : Math.max(value - step, 0);
  }

  @Override
  long @Nullable [] plainChoices(T value) {
    var own = domain.plainChoices(value);
    return own == null || before == null ? own : then(new long[] {0, 0}, own);
  }

  @Override
  String shape() {
    return before == null ? domain.shape() : "again(" + domain.shape() + ")";
  }
}
