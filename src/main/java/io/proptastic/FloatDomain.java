package io.proptastic;

import org.jspecify.annotations.Nullable;

/**
 * {@code float}s, all of them unless bounded: {@code floats().atLeast(0).lessThan(1)}. Drawn by
 * {@code doubles()}'s laws in {@code float}'s own range, so {@code Float.MAX_VALUE} is an end, not
 * an infinity a rounded {@code double} lands on: a whole number first, then one with a short
 * fraction, then anything in range, shrinking to {@code 0.0f} if it can (decision 88).
 *
 * <p>Unbounded, it also draws {@code NaN}, the infinities, {@code -0.0f} and the smallest
 * subnormal, {@code Float.MIN_VALUE}, one try in 16 among them; {@code .finite()} or any bound
 * leaves them out. Any domain whose range holds one draws {@code doubles()}' finite edges as
 * floats, one try in 16 (decisions 145 and 157).
 */
public final class FloatDomain extends RangeDomain<Float, FloatDomain> {
  /** The unbounded edges, in this order, as {@code doubles()} has its own. */
  private static final float[] SPECIALS = {
    Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, -0.0f, Float.MIN_VALUE
  };

  private static final double SPECIAL = 1.0 / 16;

  /**
   * The doubles' finite edges as floats, in their order, each the nearest float but where that
   * would be another edge or zero: the largest float below a half, 2^24 and the float after it, and
   * {@code Float.MIN_NORMAL} (decision 157).
   */
  static final double[] FINITE_EDGES = {
    0.1f,
    -0.1f,
    0.2f,
    -0.2f,
    0.3f,
    -0.3f,
    1.15f,
    -1.15f,
    0.29f,
    -0.29f,
    4.35f,
    -4.35f,
    0.5f,
    -0.5f,
    1.5f,
    2.5f,
    -2.5f,
    0.49999997f,
    0x1p24f,
    0x1p24f + 2,
    Float.MIN_NORMAL,
    1.0E7f,
    0.001f
  };

  /** The finite edges in range, in order. */
  private final double[] edges;

  private final float min;
  private final float max;
  private final boolean specials;

  private FloatDomain(float min, float max, boolean specials) {
    super("floats()");
    if (Float.isNaN(min) || Float.isNaN(max) || !(min <= max)) {
      throw new RangeDomain.Empty(min, max);
    }
    this.min = min;
    this.max = max;
    this.specials = specials;
    this.edges = DoubleDomain.within(FINITE_EDGES, min, max);
  }

  /** Every float, NaN and the infinities included: {@code floats()}. */
  static FloatDomain all() {
    return new FloatDomain(-Float.MAX_VALUE, Float.MAX_VALUE, true);
  }

  /** Finite numbers only: no {@code NaN} and no infinities. A bounded range is always finite. */
  public FloatDomain finite() {
    return new FloatDomain(min, max, false);
  }

  @Override
  FloatDomain lower(long n, boolean inclusive) {
    return lower((double) n, inclusive);
  }

  @Override
  FloatDomain upper(long n, boolean inclusive) {
    return upper((double) n, inclusive);
  }

  /** The least float at or above {@code n}, or above it when not {@code inclusive}. */
  @Override
  FloatDomain lower(double n, boolean inclusive) {
    float bound = (float) n;
    if (bound < n || (!inclusive && bound == n)) {
      bound = Math.nextUp(bound);
    }
    return new FloatDomain(bound, max, false);
  }

  /** The greatest float at or below {@code n}, or below it when not {@code inclusive}. */
  @Override
  FloatDomain upper(double n, boolean inclusive) {
    float bound = (float) n;
    if (bound > n || (!inclusive && bound == n)) {
      bound = Math.nextDown(bound);
    }
    return new FloatDomain(min, bound, false);
  }

  @Override
  String shape() {
    return "floats[" + min + "," + max + "]" + (specials ? "+special" : "");
  }

  @Override
  Float drawFrom(Source source) {
    return source.near(this, drawn(source));
  }

  /**
   * The float next to {@code value} or 2^k from it, in float's own arithmetic, as doubles take
   * theirs (decision 171); held to the range. NaN and the infinities have none.
   */
  @Override
  @Nullable Float neighbour(Float value, long hint) {
    float from = value;
    if (!Float.isFinite(from)) {
      return null;
    }
    boolean up = (hint & 1) == 0;
    float moved;
    if (DoubleDomain.nextOne(hint)) {
      moved = up ? Math.nextUp(from) : Math.nextDown(from);
    } else {
      float step = Math.scalb(1.0f, DoubleDomain.power(hint));
      moved = up ? from + step : from - step;
    }
    return Math.max(min, Math.min(max, moved));
  }

  private float drawn(Source source) {
    // Between two floats, a double rounds to one of them, so it stays in range.
    var number = (float) DoubleDomain.number(source, min, max);
    if (specials && source.flag(SPECIAL)) {
      return SPECIALS[(int) source.even(SPECIALS.length - 1)];
    }
    if (edges.length > 0 && source.flag(DoubleDomain.FINITE_EDGE)) {
      return (float) edges[(int) source.even(edges.length - 1L)];
    }
    return number;
  }
}
