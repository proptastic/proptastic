package io.proptastic;

import io.proptastic.core.Plain;

/**
 * The bound words for numbers, all in this one class so they're easy to rename: {@code
 * integers().atLeast(1).atMost(100)}. Each bound replaces the one on its side; an empty range is
 * refused at once. Size and length bounds are in {@link io.proptastic.bounds.Bounds}.
 */
public abstract sealed class RangeDomain<T, S extends RangeDomain<T, S>> extends Domain<T>
    permits IntegerDomain, LongDomain, DoubleDomain, FloatDomain {
  /** How the domain was written so far, {@code integers().atLeast(10)}, for an error to quote. */
  String said;

  RangeDomain(String said) {
    this.said = said;
  }

  /** Thrown inside proptastic for an empty range, then said again in the person's words. */
  static final class Empty extends RuntimeException {
    private static final long serialVersionUID = 1L;
    final String min;
    final String max;

    Empty(Object min, Object max) {
      super("an empty range", null, false, false);
      this.min = String.valueOf(min);
      this.max = String.valueOf(max);
    }
  }

  /** {@code next}, one bound word on, said as the person wrote it; an empty range explained. */
  private S word(String word, java.util.function.Supplier<S> next) {
    var written = said + "." + word;
    try {
      S domain = next.get();
      domain.said = written;
      return domain;
    } catch (Empty e) {
      var base = said.contains(".") ? said.substring(0, said.indexOf('.')) : said;
      throw new IllegalArgumentException(
          Plain.format(
              "proptastic: %s has no values, because %s is above %s.\nSwap the bounds, or drop one:\n  %s.atLeast(%s).atMost(%s)",
              written, e.min, e.max, base, e.max, e.min));
    }
  }

  /** The domain with a new lower end, {@code n} itself in it if {@code inclusive}. */
  abstract S lower(long n, boolean inclusive);

  abstract S upper(long n, boolean inclusive);

  /**
   * As {@link #lower(long, boolean)}, for a {@code double} bound; whole domains need a whole one.
   */
  S lower(double n, boolean inclusive) {
    return lower(whole(n), inclusive);
  }

  S upper(double n, boolean inclusive) {
    return upper(whole(n), inclusive);
  }

  private static long whole(double n) {
    if (n != Math.rint(n) || Double.isInfinite(n)) {
      throw new IllegalArgumentException("a whole number's bound must be whole: " + n);
    }
    return (long) n;
  }

  /** {@code n} or more. */
  public final S atLeast(long n) {
    return word("atLeast(" + n + ")", () -> lower(n, true));
  }

  /** {@code n} or less. */
  public final S atMost(long n) {
    return word("atMost(" + n + ")", () -> upper(n, true));
  }

  /** More than {@code n}. */
  public final S greaterThan(long n) {
    return word("greaterThan(" + n + ")", () -> lower(n, false));
  }

  /** Less than {@code n}. */
  public final S lessThan(long n) {
    return word("lessThan(" + n + ")", () -> upper(n, false));
  }

  /** {@code n} or more. */
  public final S atLeast(double n) {
    return word("atLeast(" + n + ")", () -> lower(n, true));
  }

  /** {@code n} or less. */
  public final S atMost(double n) {
    return word("atMost(" + n + ")", () -> upper(n, true));
  }

  /** More than {@code n}. */
  public final S greaterThan(double n) {
    return word("greaterThan(" + n + ")", () -> lower(n, false));
  }

  /** Less than {@code n}. */
  public final S lessThan(double n) {
    return word("lessThan(" + n + ")", () -> upper(n, false));
  }
}
