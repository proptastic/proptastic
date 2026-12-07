package io.proptastic;

import io.proptastic.core.Plain;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Exact decimals, {@code BigDecimal}s: {@code decimals().atLeast(BigDecimal.ZERO).places(2)}. A
 * scale, the places after the point, from 0 to {@code .places(n)}'s most (10 unless said), then an
 * unscaled whole number in one 64-bit choice, zigzagged from zero as integers are; so a
 * counterexample shrinks toward fewer places, then toward zero, or the bound nearest it. About one
 * try in five is an edge: zero at the most places, a tie halfway between two values, a value at the
 * most places, or the drawn value at one place more, equal but not the same (decision 82).
 */
public final class DecimalDomain extends Domain<BigDecimal> {
  /** The most places after the point unless {@code .places(n)} says. */
  static final int PLACES = 10;

  private static final BigInteger LONG_MIN = BigInteger.valueOf(Long.MIN_VALUE);
  private static final BigInteger LONG_MAX = BigInteger.valueOf(Long.MAX_VALUE);

  /** One end: a value, and whether it's in the range. */
  private record End(BigDecimal value, boolean inclusive) {}

  private final String said;
  private final @Nullable End low;
  private final @Nullable End high;
  private final int places;
  private final int fewest;
  private final Whole[] unscaled;

  private DecimalDomain(String said, @Nullable End low, @Nullable End high, int places) {
    if (places < 0) {
      throw new IllegalArgumentException("proptastic: " + said + " can't have fewer than 0 places");
    }
    this.said = said;
    this.low = low;
    this.high = high;
    this.places = places;
    this.unscaled = new Whole[places + 1];
    int first = -1;
    for (int scale = places; scale >= 0; scale--) {
      var range = range(scale);
      if (range != null) {
        unscaled[scale] = new Whole(range[0], range[1]);
        first = scale;
      }
    }
    if (first < 0) {
      throw new IllegalArgumentException(
          Plain.format("proptastic: %s has no values with at most %d places", said, places));
    }
    this.fewest = first;
  }

  static DecimalDomain all() {
    return new DecimalDomain("decimals()", null, null, PLACES);
  }

  /**
   * The unscaled values at {@code scale} the bounds allow, {@code {least, most}}; null when there
   * are none. Refused when one needs more than 64 bits: a choice holds no more.
   */
  private long @Nullable [] range(int scale) {
    var least = low == null ? LONG_MIN : scaled(low, scale, true);
    var most = high == null ? LONG_MAX : scaled(high, scale, false);
    if (least.compareTo(most) > 0) {
      return null;
    }
    if (least.compareTo(LONG_MIN) < 0 || most.compareTo(LONG_MAX) > 0) {
      throw new IllegalArgumentException(
          Plain.format(
              ("proptastic: %s needs an unscaled value past 64 bits at %d places, the most one choice"
                  + " holds: bound it within ±9,223,372,036,854,775,807 at that scale, or draw"
                  + " fewer places"),
              said,
              scale));
    }
    return new long[] {least.longValueExact(), most.longValueExact()};
  }

  /** An end's value at {@code scale} as an unscaled whole number, rounded into the range. */
  private static BigInteger scaled(End end, int scale, boolean lower) {
    var exact = end.value().movePointRight(scale);
    var whole = exact.setScale(0, lower ? RoundingMode.CEILING : RoundingMode.FLOOR);
    boolean onIt = whole.compareTo(exact) == 0;
    if (onIt && !end.inclusive()) {
      whole = whole.add(lower ? BigDecimal.ONE : BigDecimal.ONE.negate());
    }
    return whole.toBigIntegerExact();
  }

  /** {@code value} or more. */
  public DecimalDomain atLeast(BigDecimal value) {
    return new DecimalDomain(word("atLeast", value), new End(value, true), high, places);
  }

  /** {@code value} or less. */
  public DecimalDomain atMost(BigDecimal value) {
    return new DecimalDomain(word("atMost", value), low, new End(value, true), places);
  }

  /** More than {@code value}. */
  public DecimalDomain greaterThan(BigDecimal value) {
    return new DecimalDomain(word("greaterThan", value), new End(value, false), high, places);
  }

  /** Less than {@code value}. */
  public DecimalDomain lessThan(BigDecimal value) {
    return new DecimalDomain(word("lessThan", value), low, new End(value, false), places);
  }

  /** At most {@code most} places after the point: {@code .places(2)} for cents. */
  public DecimalDomain places(int most) {
    return new DecimalDomain(said + ".places(" + most + ")", low, high, most);
  }

  private String word(String word, BigDecimal value) {
    Objects.requireNonNull(value);
    return said + "." + word + "(new BigDecimal(\"" + value + "\"))";
  }

  @Override
  String shape() {
    return "decimals[" + low + "," + high + "," + places + "]";
  }

  @Override
  BigDecimal drawFrom(Source source) {
    int mark = source.mark();
    boolean edge = source.edge(DateDomain.EDGE_SHARE);
    int kind = edge ? (int) source.even(DecimalEdges.KINDS - 1L) : 0;
    int scale = fewest + (int) source.choice(places - fewest);
    var drawn = BigDecimal.valueOf(unscaled[scale].draw(source), scale);
    if (!edge) {
      return drawn;
    }
    int further = DecimalEdges.further(drawn, places);
    // a tie further along picks its place, nearest first, where there's room for one
    int place = kind == DecimalEdges.FURTHER && further > 0 ? (int) source.even(further - 1L) : 0;
    return edge(source, mark, DecimalEdges.of(kind, drawn, place, this));
  }

  /** No edge, then the value's places and its unscaled value at them. */
  @Override
  long @Nullable [] plainChoices(BigDecimal value) {
    int scale = value.scale();
    if (!holds(value) || scale < fewest) {
      return null;
    }
    var index = unscaled[scale].indexOf(value.unscaledValue().longValueExact());
    return index == null ? null : new long[] {0, scale - fewest, index};
  }

  /** Whether {@code value} is within the bounds and the places, its unscaled value in 64 bits. */
  boolean holds(BigDecimal value) {
    return value.scale() >= 0 && value.scale() <= places && holdsAnyScale(value);
  }

  /** Whether {@code value} is within the bounds, its unscaled value in 64 bits, at any scale. */
  boolean holdsAnyScale(BigDecimal value) {
    if (value.unscaledValue().bitLength() > 63) {
      return false;
    }
    boolean above =
        low == null
            || (low.inclusive()
                ? value.compareTo(low.value()) >= 0
                : value.compareTo(low.value()) > 0);
    boolean below =
        high == null
            || (high.inclusive()
                ? value.compareTo(high.value()) <= 0
                : value.compareTo(high.value()) < 0);
    return above && below;
  }

  int places() {
    return places;
  }
}
