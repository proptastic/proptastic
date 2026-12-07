package io.proptastic;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** {@code int}s, all of them unless bounded: {@code integers().atLeast(1).atMost(100)}. */
public final class IntegerDomain extends RangeDomain<Integer, IntegerDomain> {
  private final int min;
  private final int max;
  private final Whole whole;

  /** The numbers {@code .excluding(…)} left out, as its shape shows them, or empty. */
  private final String left;

  IntegerDomain(int min, int max) {
    this(min, max, new Whole(min, max).widths(), "");
  }

  private IntegerDomain(int min, int max, Whole whole, String left) {
    super("integers()");
    this.min = min;
    this.max = max;
    this.whole = whole;
    this.left = left;
  }

  @Override
  Domain<Integer> without(List<Integer> values) {
    var numbers = values.stream().map(Integer::longValue).toList();
    var rest = whole.without(numbers);
    if (rest == null) {
      throw new IllegalArgumentException(
          "proptastic: " + said + ".excluding(…) leaves no value to draw");
    }
    var domain = new IntegerDomain(min, max, rest, left + Whole.shape(numbers));
    domain.said = said + ".excluding(…)";
    return domain;
  }

  @Override
  IntegerDomain lower(long n, boolean inclusive) {
    return new IntegerDomain(fit(inclusive ? n : Math.addExact(n, 1)), max);
  }

  @Override
  IntegerDomain upper(long n, boolean inclusive) {
    return new IntegerDomain(min, fit(inclusive ? n : Math.subtractExact(n, 1)));
  }

  private static int fit(long n) {
    if (n < Integer.MIN_VALUE || n > Integer.MAX_VALUE) {
      throw new IllegalArgumentException("not an int bound: " + n);
    }
    return (int) n;
  }

  @Override
  String shape() {
    return "integers[" + min + "," + max + "]" + left;
  }

  @Override
  Integer drawFrom(Source d) {
    return (int) whole.number(d);
  }

  @Override
  long @Nullable [] plainChoices(Integer number) {
    var index = whole.indexOf(number);
    return index == null ? null : new long[] {index};
  }
}
