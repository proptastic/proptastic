package io.proptastic;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Sets of an element domain's values, in the order drawn. A drawn duplicate is dropped; a set that
 * can't reach its minimum size from the elements discards the try.
 */
public final class SetDomain<T> extends SizedDomain<Set<T>, SetDomain<T>> {
  private final Domain<T> element;

  SetDomain(Domain<T> element, int min, int max, double average) {
    super(min, max, average);
    this.element = element;
  }

  @Override
  SetDomain<T> sized(int min, int max, double average) {
    return new SetDomain<>(element, min, max, average);
  }

  @Override
  String shape() {
    return "sets(" + element.shape() + ")[" + min + "," + max + "]" + averaged(average);
  }

  @Override
  Set<T> drawFrom(Source d) {
    int depth = d.sizing();
    var out = new LinkedHashSet<T>();
    for (int drawn = 0; out.size() < min; drawn++) {
      if (drawn > 10 * min + Source.FILTER_ATTEMPTS) {
        throw new Source.Rejected("sets(…)", "too few distinct elements for a set of " + min);
      }
      out.add(d.draw(element));
    }
    while (out.size() < max && d.flag(more())) {
      out.add(d.draw(element));
    }
    d.sized(depth, Sizes.Kind.SET, out.size());
    return out;
  }
}
