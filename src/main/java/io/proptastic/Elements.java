package io.proptastic;

import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * One of the values given, each as likely, the first the simplest: {@code elements("buy", "sell")}.
 * {@code .excluding(…)} takes values out of the list, so none is drawn.
 */
final class Elements<T> extends Domain<T> {
  private final List<T> values;

  Elements(List<T> values) {
    this.values = values;
  }

  @Override
  T drawFrom(Source d) {
    return values.get((int) d.even(values.size() - 1));
  }

  @Override
  long @Nullable [] plainChoices(T value) {
    int index = values.indexOf(value);
    return index < 0 ? null : new long[] {index};
  }

  @Override
  String shape() {
    return "elements("
        + values.size()
        + ":"
        + Integer.toHexString(values.toString().hashCode())
        + ")";
  }

  @Override
  Domain<T> without(List<T> excluded) {
    var out = Set.copyOf(excluded);
    var rest = values.stream().filter(value -> !out.contains(value)).toList();
    if (rest.isEmpty()) {
      throw new IllegalArgumentException(
          "proptastic: elements(…).excluding(…) leaves no value to draw");
    }
    return new Elements<>(rest);
  }
}
