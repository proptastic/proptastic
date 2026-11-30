package io.proptastic;

/**
 * A domain with a weight, as {@code weighted(3, elements(BUY))} makes it: drawn as its domain is,
 * and by {@code oneOf} in proportion to its weight, a domain without one weighing 1.
 */
final class Weighted<T> extends Domain<T> {
  private final int weight;
  private final Domain<T> domain;

  Weighted(int weight, Domain<T> domain) {
    if (weight < 1) {
      throw new IllegalArgumentException("weighted() needs a weight of 1 or more, not " + weight);
    }
    this.weight = weight;
    this.domain = domain;
  }

  /** How much {@code domain} weighs in a {@code oneOf}: its weight, or 1 without one. */
  static int of(Domain<?> domain) {
    return domain instanceof Weighted<?> weighted ? weighted.weight : 1;
  }

  @Override
  T drawFrom(Source source) {
    return source.draw(domain);
  }

  @Override
  String shape() {
    return weight + "*" + domain.shape();
  }
}
