package io.proptastic;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/// One of the values given, each as likely, the first the simplest: `elements("buy", "sell")`.
/// `.excluding(…)` takes values out of the list, so none is drawn.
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

  /// `elements(2:<hash>)`, the hash of the values as a list prints them, but each value that prints
  /// as Object's own toString by its class instead, so the key file a corpus commits is the same on
  /// every run.
  @Override
  String shape() {
    var described =
        values.stream().map(Elements::described).collect(Collectors.joining(", ", "[", "]"));
    return "elements(" + values.size() + ":" + Integer.toHexString(described.hashCode()) + ")";
  }

  /// `value` as a list prints it, unless it prints as Object's toString, by an identity hash that
  /// differs on every run: then by its class's name, or `lambda` for a lambda, whose class is named
  /// by where the JVM put it.
  static String described(@Nullable Object value) {
    if (value == null || !printsByIdentity(value.getClass())) {
      return String.valueOf(value);
    }
    return value.getClass().isHidden() ? "lambda" : value.getClass().getName();
  }

  /// Whether `type`'s toString is Object's own.
  private static boolean printsByIdentity(Class<?> type) {
    try {
      return type.getMethod("toString").getDeclaringClass() == Object.class;
    } catch (NoSuchMethodException e) {
      throw new IllegalStateException("every class has toString", e);
    }
  }

  /// The kinds of value among them: each class, and each constant of an enum.
  @Override
  int cases() {
    var kinds = new HashSet<Object>();
    for (var value : values) {
      if (value != null) {
        kinds.add(value instanceof Enum<?> ? value : value.getClass());
      }
    }
    return Math.max(1, kinds.size());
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
