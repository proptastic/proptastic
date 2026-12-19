package io.proptastic.bounds;

import io.proptastic.Bound;

/// The size and length bounds, behind their own static import: `import static
/// io.proptastic.bounds.Bounds.*;`, then `lists(ops).ofSize(atLeast(1), atMost(50))`. Number bounds
/// are methods on the number domains, in `RangeDomain`.
public final class Bounds {
  private Bounds() {}

  /// `n` or more.
  ///
  /// ```java
  /// forAll(lists(integers()).ofSize(atLeast(1))).check(xs -> assertFalse(xs.isEmpty()));
  /// ```
  public static Bound atLeast(int n) {
    return new Bound(true, n);
  }

  /// `n` or fewer.
  ///
  /// ```java
  /// forAll(strings().ofLength(atMost(8)))
  ///     .check(text -> assertTrue(text.codePointCount(0, text.length()) <= 8));
  /// ```
  public static Bound atMost(int n) {
    return new Bound(false, n);
  }

  /// More than `n`.
  ///
  /// ```java
  /// forAll(sets(integers()).ofSize(greaterThan(1)))
  ///     .check(numbers -> assertTrue(numbers.size() > 1));
  /// ```
  public static Bound greaterThan(int n) {
    return new Bound(true, Math.addExact(n, 1));
  }

  /// Fewer than `n`.
  ///
  /// ```java
  /// forAll(lists(booleans()).ofSize(lessThan(4))).check(flags -> assertTrue(flags.size() < 4));
  /// ```
  public static Bound lessThan(int n) {
    return new Bound(false, n - 1);
  }
}
