package io.proptastic;

import org.jspecify.annotations.Nullable;

/// A domain with edge values of your own, `.edges(…)`: drawn as `oneOf(weighted(7, domain),
/// elements(values))` draws, a part, then its value, so its draws and its shape are that one's. An
/// edge says the choices the domain draws it from plainly, and a plain value that is an edge says
/// its edge's, so a counterexample shrinks to the smallest value that fails (decision 80).
final class EdgesOfYourOwn<T> extends Domain<T> {
  private static final long LAST = Domain.EDGES_ONE_IN - 1L;

  private final Domain<T> domain;
  private final Domain<T> edges;
  private final String shape;

  EdgesOfYourOwn(Domain<T> domain, Domain<T> edges) {
    this.domain = domain;
    this.edges = edges;
    this.shape =
        Proptastic.oneOf(Proptastic.weighted(Domain.EDGES_ONE_IN - 1, domain), edges).shape();
  }

  @Override
  T drawFrom(Source source) {
    int mark = source.mark();
    if (source.even(LAST) < LAST) {
      T value = domain.drawFrom(source);
      var index = edges.plainChoices(value);
      source.asEdge(mark, this, value, index == null ? null : then(new long[] {LAST}, index));
      return value;
    }
    return edge(source, mark, edges.drawFrom(source));
  }

  @Override
  String shape() {
    return shape;
  }

  @Override
  int cases() {
    return domain.cases();
  }

  /// The domain's part, then its choices for `value`.
  @Override
  long @Nullable [] plainChoices(T value) {
    var plain = domain.plainChoices(value);
    return plain == null ? null : then(new long[] {0}, plain);
  }
}
