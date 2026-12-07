package io.proptastic;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** {@code long}s, all of them unless bounded: {@code longs().atLeast(1).atMost(1_000_000)}. */
public final class LongDomain extends RangeDomain<Long, LongDomain> {
  private final long min;
  private final long max;
  private final Whole whole;

  /** The numbers {@code .excluding(…)} left out, as its shape shows them, or empty. */
  private final String left;

  LongDomain(long min, long max) {
    this(min, max, new Whole(min, max).widths(), "");
  }

  private LongDomain(long min, long max, Whole whole, String left) {
    super("longs()");
    this.min = min;
    this.max = max;
    this.whole = whole;
    this.left = left;
  }

  @Override
  Domain<Long> without(List<Long> values) {
    var rest = whole.without(values);
    if (rest == null) {
      throw new IllegalArgumentException(
          "proptastic: " + said + ".excluding(…) leaves no value to draw");
    }
    var domain = new LongDomain(min, max, rest, left + Whole.shape(values));
    domain.said = said + ".excluding(…)";
    return domain;
  }

  @Override
  LongDomain lower(long n, boolean inclusive) {
    return new LongDomain(inclusive ? n : Math.addExact(n, 1), max);
  }

  @Override
  LongDomain upper(long n, boolean inclusive) {
    return new LongDomain(min, inclusive ? n : Math.subtractExact(n, 1));
  }

  @Override
  String shape() {
    return "longs[" + min + "," + max + "]" + left;
  }

  @Override
  Long drawFrom(Source d) {
    return whole.number(d);
  }

  @Override
  long @Nullable [] plainChoices(Long number) {
    var index = whole.indexOf(number);
    return index == null ? null : new long[] {index};
  }
}
