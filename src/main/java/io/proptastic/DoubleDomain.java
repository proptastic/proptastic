package io.proptastic;

import org.jspecify.annotations.Nullable;

/**
 * {@code double}s, all of them unless bounded: {@code doubles().atLeast(0).lessThan(1)}. A try
 * draws a whole number first, then one with a short fraction, then anything in range: so a
 * counterexample shrinks to the plainest number that still fails, {@code 0.0} if it can.
 *
 * <p>Unbounded, it also draws {@code NaN}, the two infinities, {@code -0.0} and the smallest
 * subnormal, one try in 16 among them, where comparisons, {@code Math.max}, sorting, {@code equals}
 * and division break; {@code .finite()} or any bound leaves them out. One is drawn in place of a
 * number drawn first, so a failure that number shares shrinks to it: a special is always more
 * choices than the number beside it.
 *
 * <p>Any domain whose range holds one, bounded or {@code .finite()}, draws the finite edges one try
 * in 16: the amounts of money binary can't hold, {@code 0.1}, {@code 0.2}, {@code 0.3}, {@code
 * 1.15}, {@code 0.29} and {@code 4.35}, each either way; then the rounding ties {@code 0.5}, {@code
 * 1.5} and {@code 2.5}, the largest double below a half, 2^53 and the double after it, {@code
 * Double.MIN_NORMAL}, and {@code 1.0E7} and {@code 0.001}, where {@code toString} turns to
 * scientific notation and back (decisions 145 and 157).
 */
public final class DoubleDomain extends RangeDomain<Double, DoubleDomain> {
  /** Fractions in sixteenths: short to print, exact in binary. */
  private static final int SIXTEENTHS = 16;

  private static final long UNIT = 1L << 53;

  /** Any number's ends: the fraction 0, the range's minimum, and the whole unit, its maximum. */
  private static final long[] ENDS = {0, UNIT};

  /** How often any number is one of its ends: each as often as any choice is its largest. */
  private static final double AT_AN_END = 1.0 / 8;

  /**
   * The unbounded edges, in this order: NaN, the infinities, -0.0 and the smallest subnormal, where
   * code that compares, sorts, divides or normalises breaks (decision 88).
   */
  private static final double[] SPECIALS = {
    Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -0.0, Double.MIN_VALUE
  };

  /** How often an unbounded double is one of {@link #SPECIALS}. */
  private static final double SPECIAL = 1.0 / 16;

  /**
   * The finite edges, in this order: amounts of money binary can't hold (decision 145), then
   * rounding ties and the values printing turns on (decision 157). Drawn by any domain whose range
   * holds one, bounded or not.
   */
  static final double[] FINITE_EDGES = {
    0.1,
    -0.1,
    0.2,
    -0.2,
    0.3,
    -0.3,
    1.15,
    -1.15,
    0.29,
    -0.29,
    4.35,
    -4.35,
    0.5,
    -0.5,
    1.5,
    2.5,
    -2.5,
    0.49999999999999994,
    0x1p53,
    0x1p53 + 2,
    Double.MIN_NORMAL,
    1.0E7,
    0.001
  };

  /** How often a domain with a finite edge in range draws one. */
  static final double FINITE_EDGE = 1.0 / 16;

  /** The finite edges in range, in order. */
  private final double[] edges;

  private final double min;
  private final double max;

  /** Whether NaN and the infinities are drawn too: unbounded and not {@code finite()}. */
  private final boolean specials;

  DoubleDomain(double min, double max) {
    this(min, max, false);
  }

  /** Every double, NaN and the infinities included: {@code doubles()}. */
  static DoubleDomain all() {
    return new DoubleDomain(-Double.MAX_VALUE, Double.MAX_VALUE, true);
  }

  private DoubleDomain(double min, double max, boolean specials) {
    super("doubles()");
    if (Double.isNaN(min) || Double.isNaN(max) || !(min <= max)) {
      throw new RangeDomain.Empty(min, max);
    }
    this.min = min;
    this.max = max;
    this.specials = specials;
    this.edges = within(FINITE_EDGES, min, max);
  }

  /** {@code edges} in {@code [min, max]}, in order. */
  static double[] within(double[] edges, double min, double max) {
    return java.util.Arrays.stream(edges).filter(edge -> edge >= min && edge <= max).toArray();
  }

  /** Finite numbers only: no {@code NaN} and no infinities. A bounded range is always finite. */
  public DoubleDomain finite() {
    return new DoubleDomain(min, max, false);
  }

  @Override
  DoubleDomain lower(long n, boolean inclusive) {
    return lower((double) n, inclusive);
  }

  @Override
  DoubleDomain upper(long n, boolean inclusive) {
    return upper((double) n, inclusive);
  }

  @Override
  DoubleDomain lower(double n, boolean inclusive) {
    return new DoubleDomain(inclusive ? n : Math.nextUp(n), max);
  }

  @Override
  DoubleDomain upper(double n, boolean inclusive) {
    return new DoubleDomain(min, inclusive ? n : Math.nextDown(n));
  }

  @Override
  String shape() {
    return "doubles[" + min + "," + max + "]" + (specials ? "+special" : "");
  }

  @Override
  Double drawFrom(Source source) {
    return source.near(this, drawn(source));
  }

  /**
   * The double next to {@code value} or 2^k from it, a law's near draw's neighbour (decision 171):
   * up where {@code hint}'s bit 0 is clear; the next double where {@code hint >>> 1} mod 3 is 0,
   * else 2^((hint >>> 3) mod 121 - 60) away; held to the range. NaN and the infinities have none.
   */
  @Override
  @Nullable Double neighbour(Double value, long hint) {
    double from = value;
    if (!Double.isFinite(from)) {
      return null;
    }
    boolean up = (hint & 1) == 0;
    double moved;
    if (nextOne(hint)) {
      moved = up ? Math.nextUp(from) : Math.nextDown(from);
    } else {
      double step = Math.scalb(1.0, power(hint));
      moved = up ? from + step : from - step;
    }
    return Math.max(min, Math.min(max, moved));
  }

  /** Whether a near draw's {@code hint} takes the next number along, not one 2^k away. */
  static boolean nextOne(long hint) {
    return Long.remainderUnsigned(hint >>> 1, 3) == 0;
  }

  /** The power of two a near draw's {@code hint} moves a number by: -60 to 60. */
  static int power(long hint) {
    return (int) Long.remainderUnsigned(hint >>> 3, 121) - 60;
  }

  private double drawn(Source source) {
    double number = number(source);
    // After the number, so a special is always more choices than the number beside it: shrinking
    // prefers fewer, and lowering the flag leaves that number.
    if (specials && source.flag(SPECIAL)) {
      return SPECIALS[(int) source.even(SPECIALS.length - 1)];
    }
    // after the specials' flag, so a special's choices are as they were
    if (edges.length > 0 && source.flag(FINITE_EDGE)) {
      return edges[(int) source.even(edges.length - 1L)];
    }
    return number;
  }

  /** A finite number in range: a whole one, one with sixteenths, or any. */
  private double number(Source source) {
    return number(source, min, max);
  }

  /**
   * A finite number in {@code [min, max]}: a whole one, one with sixteenths, or any, as {@code
   * doubles()} draws one; {@code floats()} draws its own by the same laws.
   */
  static double number(Source source, double min, double max) {
    double lo = Math.ceil(min);
    double hi = Math.floor(max);
    // A range of one whole number, [0, 1), would draw it a third of the time as the whole kind:
    // it's drawn with sixteenths instead, as their 0, and still shrinks to it.
    long kind = lo < hi ? source.even(2) : lo == hi ? 1 + source.even(1) : 2;
    if (kind < 2) {
      long whole =
          new Whole((long) Math.max(lo, Long.MIN_VALUE), (long) Math.min(hi, Long.MAX_VALUE))
              .draw(source);
      double value = whole;
      if (kind == 1) {
        double fraction = (double) source.even(SIXTEENTHS - 1) / SIXTEENTHS;
        value = whole < 0 ? value - fraction : value + fraction;
      }
      if (value >= min && value <= max) {
        return value + 0.0; // no -0.0 from a whole 0
      }
    }
    double fraction = (double) source.even(UNIT, ENDS, AT_AN_END) / UNIT;
    double value = min * (1 - fraction) + max * fraction;
    return Math.max(min, Math.min(max, value));
  }
}
