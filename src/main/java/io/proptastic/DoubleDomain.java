package io.proptastic;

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
    double number = number(source);
    // After the number, so a special is always more choices than the number beside it: shrinking
    // prefers fewer, and lowering the flag leaves that number.
    if (specials && source.flag(SPECIAL)) {
      return SPECIALS[(int) source.even(SPECIALS.length - 1)];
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
