package io.proptastic;

/**
 * A collection's domain, sized by bounds: {@code ofSize(atLeast(1), atMost(50))}, {@code
 * ofSize(atMost(50))}, {@code ofSize(n)} or {@code nonEmpty()}. Without a size, a collection is 0
 * to {@value #MAX} long and usually short.
 */
public abstract sealed class SizedDomain<T, S extends SizedDomain<T, S>> extends Domain<T>
    permits ListDomain, SetDomain, MapDomain {
  /** The longest a collection is unless sized. */
  static final int MAX = 100;

  /** A collection's chance of one more element, at random: on average about 7 elements. */
  static final double MORE = 0.875;

  final int min;
  final int max;

  SizedDomain(int min, int max) {
    this.min = min;
    this.max = max;
  }

  abstract S sized(int min, int max);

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
