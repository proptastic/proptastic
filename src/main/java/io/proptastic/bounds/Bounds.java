package io.proptastic.bounds;

import io.proptastic.Bound;

/**
 * The size and length bounds, behind their own static import: {@code import static
 * io.proptastic.bounds.Bounds.*;}, then {@code lists(ops).ofSize(atLeast(1), atMost(50))}.
 * Number bounds are methods on the number domains, in {@code RangeDomain}.
 */
public final class Bounds {
  private Bounds() {}

  /** {@code n} or more. */
  public static Bound atLeast(int n) {
    return new Bound(true, n);
  }

  /** {@code n} or fewer. */
  public static Bound atMost(int n) {
    return new Bound(false, n);
  }

  /** More than {@code n}. */
  public static Bound greaterThan(int n) {
    return new Bound(true, Math.addExact(n, 1));
  }

  /** Fewer than {@code n}. */
  public static Bound lessThan(int n) {
    return new Bound(false, n - 1);
  }
}
