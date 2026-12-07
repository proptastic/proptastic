package io.proptastic;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * One of a law's three draws, {@code a}, {@code b} or {@code c}: drawn from its domain, or, one try
 * in 4, drawn again from the choices the draw before it took, a separate value equal to it if its
 * type's {@code equals} is any good, as the laws turn on equal values that two independent draws
 * seldom give (decisions 150 and 151). A set flag takes no choices of the value's own, and
 * shrinking lowers it to draw the value on its own again.
 */
final class Again<T> extends Domain<T> {
  /** How often a draw is drawn again from the one before's choices. */
  static final double SAME = 1.0 / 4;

  private final Domain<T> domain;

  /** The draw before, whose choices this one can draw again; none for the first. */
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
    int mark = source.mark();
    var value = domain.drawFrom(source);
    source.remember(this, source.since(mark));
    return value;
  }

  @Override
  long @Nullable [] plainChoices(T value) {
    var own = domain.plainChoices(value);
    return own == null || before == null ? own : then(new long[] {0}, own);
  }

  @Override
  String shape() {
    return before == null ? domain.shape() : "again(" + domain.shape() + ")";
  }
}
