package io.proptastic;

/** {@code long}s, all of them unless bounded: {@code longs().atLeast(1).atMost(1_000_000)}. */
public final class LongDomain extends RangeDomain<Long, LongDomain> {
  private final long min;
  private final long max;
  private final Whole whole;

  LongDomain(long min, long max) {
    super("longs()");
    this.min = min;
    this.max = max;
    this.whole = new Whole(min, max);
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
    return "longs[" + min + "," + max + "]";
  }

  @Override
  Long drawFrom(Source d) {
    return whole.draw(d.choices());
  }
}
