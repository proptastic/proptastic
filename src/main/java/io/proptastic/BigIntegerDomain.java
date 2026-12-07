package io.proptastic;

import java.math.BigInteger;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Integers of any size, {@code BigInteger}s: -2^127 to 2^127-1 unless bounded (a bound past it
 * moves the other end a range's width beyond), the range Rust's {@code i128} has, so the two
 * editions draw the same values from the same choices: {@code
 * bigIntegers().atLeast(BigInteger.ZERO)}. As {@code integers()} does, it orders the range from the
 * value nearest 0 outwards, the positive before the negative, and draws an index into that order;
 * an index past 64 bits is written as several 64-bit choices, the most significant first, as many
 * as the range needs (decision 87). A counterexample shrinks toward 0, or the bound nearest it.
 */
public final class BigIntegerDomain extends Domain<BigInteger> {
  /** The unbounded range's ends: {@code i128}'s. */
  static final BigInteger LEAST = BigInteger.ONE.shiftLeft(127).negate();

  static final BigInteger MOST = BigInteger.ONE.shiftLeft(127).subtract(BigInteger.ONE);

  private final String said;
  private final @Nullable BigInteger low;
  private final @Nullable BigInteger high;
  private final BigInteger min;
  private final BigInteger max;
  private final BigInteger origin;
  private final BigInteger near;
  private final BigInteger span;
  private final boolean upper;

  /**
   * The width edges in range that aren't its ends, as the indexes that draw them (decision 149).
   */
  private final BigInteger[] widths;

  private BigIntegerDomain(String said, @Nullable BigInteger low, @Nullable BigInteger high) {
    this.said = said;
    this.low = low;
    this.high = high;
    var width = MOST.subtract(LEAST);
    var min =
        low != null
            ? low
            : high != null && high.compareTo(LEAST) < 0 ? high.subtract(width) : LEAST;
    var max = high != null ? high : low != null && low.compareTo(MOST) > 0 ? low.add(width) : MOST;
    if (min.compareTo(max) > 0) {
      throw TimeBounds.empty(said, min, max);
    }
    this.min = min;
    this.max = max;
    origin = min.max(BigInteger.ZERO.min(max));
    var up = max.subtract(origin);
    var down = origin.subtract(min);
    near = up.min(down);
    upper = up.compareTo(down) > 0;
    span = up.add(down);
    widths =
        java.util.Arrays.stream(widths(min, max)).map(this::indexOf).toArray(BigInteger[]::new);
  }

  /** The width edges between {@code min} and {@code max}, neither of them, in order. */
  private static BigInteger[] widths(BigInteger min, BigInteger max) {
    return java.util.Arrays.stream(Whole.WIDTHS)
        .mapToObj(BigInteger::valueOf)
        .filter(edge -> edge.compareTo(min) > 0 && edge.compareTo(max) < 0)
        .toArray(BigInteger[]::new);
  }

  static BigIntegerDomain all() {
    return new BigIntegerDomain("bigIntegers()", null, null);
  }

  /** {@code n} or more. */
  public BigIntegerDomain atLeast(BigInteger n) {
    return new BigIntegerDomain(word("atLeast", n), n, high);
  }

  /** {@code n} or less. */
  public BigIntegerDomain atMost(BigInteger n) {
    return new BigIntegerDomain(word("atMost", n), low, n);
  }

  /** More than {@code n}. */
  public BigIntegerDomain greaterThan(BigInteger n) {
    return new BigIntegerDomain(word("greaterThan", n), n.add(BigInteger.ONE), high);
  }

  /** Less than {@code n}. */
  public BigIntegerDomain lessThan(BigInteger n) {
    return new BigIntegerDomain(word("lessThan", n), low, n.subtract(BigInteger.ONE));
  }

  private String word(String word, BigInteger n) {
    Objects.requireNonNull(n);
    return said + "." + word + "(new BigInteger(\"" + n + "\"))";
  }

  @Override
  String shape() {
    return "bigIntegers[" + min + "," + max + "]";
  }

  @Override
  BigInteger drawFrom(Source source) {
    int width = source.lean(1.0 / 16, widths.length);
    if (width >= 0) {
      source.writeWide(widths[width], span);
    }
    return at(source.wide(span));
  }

  /** The index {@link #at} gives {@code value} at, one within the range. */
  BigInteger indexOf(BigInteger value) {
    var offset = value.subtract(origin);
    var distance = offset.abs();
    if (distance.compareTo(near) > 0) {
      return near.shiftLeft(1).add(distance.subtract(near));
    }
    return offset.signum() > 0
        ? offset.shiftLeft(1).subtract(BigInteger.ONE)
        : distance.shiftLeft(1);
  }

  /** The value at {@code index} in the order: 0 is the origin, then out, the positive first. */
  BigInteger at(BigInteger index) {
    var paired = near.shiftLeft(1);
    if (index.compareTo(paired) <= 0) {
      if (index.signum() == 0) {
        return origin;
      }
      var half = index.shiftRight(1);
      return index.testBit(0) ? origin.add(half).add(BigInteger.ONE) : origin.subtract(half);
    }
    var rest = index.subtract(paired);
    return upper ? origin.add(near).add(rest) : origin.subtract(near).subtract(rest);
  }
}
