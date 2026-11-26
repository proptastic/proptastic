package io.proptastic;

import java.util.ArrayList;
import java.util.List;

/**
 * Lists of an element domain's values. Each element past the minimum is a flag, then the element's
 * own choices, so the shrinker drops an element by deleting its span.
 */
public final class ListDomain<T> extends SizedDomain<List<T>, ListDomain<T>> {
  private final Domain<T> element;

  ListDomain(Domain<T> element, int min, int max) {
    super(min, max);
    this.element = element;
  }

  @Override
  ListDomain<T> sized(int min, int max) {
    return new ListDomain<>(element, min, max);
  }

  @Override
  String shape() {
    return "lists(" + element.shape() + ")[" + min + "," + max + "]";
  }

  @Override
  List<T> drawFrom(Source d) {
    var out = new ArrayList<T>();
    while (out.size() < min) {
      out.add(d.draw(element));
    }
    while (out.size() < max && d.choices().flag(MORE)) {
      out.add(d.draw(element));
    }
    return out;
  }
}
