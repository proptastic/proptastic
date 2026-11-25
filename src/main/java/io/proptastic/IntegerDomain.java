package io.proptastic;

/** {@code int}s, all of them unless bounded: {@code integers().atLeast(1).atMost(100)}. */
public final class IntegerDomain extends RangeDomain<Integer, IntegerDomain> {
  private final int min;
  private final int max;
  private final Whole whole;

  IntegerDomain(int min, int max) {
    super("integers()");
    this.min = min;
    this.max = max;
    this.whole = new Whole(min, max);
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
    return "integers[" + min + "," + max + "]";
  }

  @Override
  Integer drawFrom(Source d) {
    return (int) whole.draw(d.choices());
  }
}
