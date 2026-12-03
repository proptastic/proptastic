package io.proptastic;

/**
 * A collection's domain, sized by bounds: {@code ofSize(atLeast(1), atMost(50))}, {@code
 * ofSize(atMost(50))}, {@code ofSize(n)} or {@code nonEmpty()}. Without a size, a collection is 0
 * to {@value #MAX} long and usually short.
 */
public abstract sealed class SizedDomain<T, S extends SizedDomain<T, S>> extends Domain<T>
    permits ListDomain, SetDomain, MapDomain, BytesDomain {
  /** The longest a collection is unless sized. */
  static final int MAX = 100;

  /** A collection's chance of one more element, at random: on average about 7 elements. */
  static final double MORE = 0.875;

  final int min;
  final int max;

  /** The average size asked for, or NaN for the minimum and about 7 more. */
  final double average;

  SizedDomain(int min, int max, double average) {
    this.min = min;
    this.max = max;
    this.average = average;
  }

  abstract S sized(int min, int max, double average);

  private S sized(int min, int max) {
    return sized(min, max, average);
  }

  /**
   * The chance of one more element past {@code min}: {@link #MORE}, or what {@code average} needs.
   */
  static double more(double average, int min) {
    if (Double.isNaN(average)) {
      return MORE;
    }
    // Each element past the minimum is one more flag, so the extra is geometric, its mean p/(1-p).
    double extra = Math.max(0, average - min);
    return extra / (extra + 1);
  }

  /** What a shape adds for an average asked for: nothing without one. */
  static String averaged(double average) {
    return Double.isNaN(average) ? "" : "~" + average;
  }

  /** {@code more(average, min)} for this domain: the chance its draws use. */
  final double more() {
    return more(average, min);
  }

  /**
   * About {@code n} elements on average, within the bounds: {@code lists(…).averageSize(20)}.
   * Without it, a collection is its minimum and about 7 more. The longest bound still cuts a draw
   * off, so an average near it comes out a little shorter.
   */
  public final S averageSize(double n) {
    if (!(n >= 0) || Double.isInfinite(n)) {
      throw new IllegalArgumentException("averageSize() needs a size of 0 or more, not " + n);
    }
    return sized(min, max, n);
  }

  /** Exactly {@code n} elements. */
  public final S ofSize(int n) {
    return ofSize(new Bound(true, n), new Bound(false, n));
  }

  /**
   * Sized by one or two bounds: {@code ofSize(atLeast(1), atMost(50))}, {@code ofSize(atMost(9))}.
   */
  public final S ofSize(Bound... bounds) {
    int[] range = Bound.apply("ofSize", MAX, bounds);
    return sized(range[0], range[1]);
  }

  /** At least one element. */
  public final S nonEmpty() {
    return sized(Math.max(1, min), Math.max(1, max));
  }
}
