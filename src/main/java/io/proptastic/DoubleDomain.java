package io.proptastic;

/**
 * Finite {@code double}s, all of them unless bounded: {@code doubles().atLeast(0).lessThan(1)}. A
 * try draws a whole number first, then one with a short fraction, then anything in range: so a
 * counterexample shrinks to the plainest number that still fails, {@code 0.0} if it can.
 */
public final class DoubleDomain extends RangeDomain<Double, DoubleDomain> {
  /** Fractions in sixteenths: short to print, exact in binary. */
  private static final int SIXTEENTHS = 16;

  private static final long UNIT = 1L << 53;

  /** Any number's ends: the fraction 0, the range's minimum, and the whole unit, its maximum. */
  private static final long[] ENDS = {0, UNIT};

  /** How often any number is one of its ends: each as often as any choice is its largest. */
  private static final double AT_AN_END = 1.0 / 8;

  private final double min;
  private final double max;

  DoubleDomain(double min, double max) {
    super("doubles()");
    if (Double.isNaN(min) || Double.isNaN(max) || !(min <= max)) {
      throw new RangeDomain.Empty(min, max);
    }
    this.min = min;
    this.max = max;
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
    return "doubles[" + min + "," + max + "]";
  }

  @Override
  Double drawFrom(Source source) {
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
