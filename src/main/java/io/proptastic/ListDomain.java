package io.proptastic;

import java.util.ArrayList;
import java.util.List;

/**
 * Lists of an element domain's values. Each element past the minimum is a flag, then the element's
 * own choices, so the shrinker drops an element by deleting its span.
 */
public final class ListDomain<T> extends SizedDomain<List<T>, ListDomain<T>> {
  private final Domain<T> element;

  ListDomain(Domain<T> element, int min, int max, double average) {
    super(min, max, average);
    this.element = element;
  }

  @Override
  ListDomain<T> sized(int min, int max, double average) {
    return new ListDomain<>(element, min, max, average);
  }

  @Override
  String shape() {
    return "lists(" + element.shape() + ")[" + min + "," + max + "]" + averaged(average);
  }

  @Override
  List<T> drawFrom(Source d) {
    int depth = d.sizing();
    var out = new ArrayList<T>();
    while (out.size() < min) {
      out.add(d.draw(element));
    }
    while (out.size() < max && d.flag(more())) {
      out.add(d.draw(element));
    }
    d.sized(depth, Sizes.Kind.LIST, out.size());
    return out;
  }
}
