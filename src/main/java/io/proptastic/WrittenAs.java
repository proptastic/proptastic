package io.proptastic;

import java.util.List;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/// A domain whose values a pin line writes as its `form` says, `.writtenAs(…)`: it draws as the
/// domain does, from the same choices and with the same shape, so saying how to write a value
/// changes no seed, corpus entry or shrink (decision 95).
final class WrittenAs<T> extends Domain<T> {
  private final Domain<T> domain;
  private final Function<? super T, String> form;

  WrittenAs(Domain<T> domain, Function<? super T, String> form) {
    this.domain = domain;
    this.form = form;
  }

  @Override
  T drawFrom(Source source) {
    T value = domain.drawFrom(source);
    // asked only when a pin line is written, never on a try that passes
    source.written(value, () -> form.apply(value));
    return value;
  }

  @Override
  String shape() {
    return domain.shape();
  }

  @Override
  int cases() {
    return domain.cases();
  }

  @Override
  long @Nullable [] plainChoices(T value) {
    return domain.plainChoices(value);
  }

  /// The domain without `values`, as it leaves them out, still written as `form`.
  @Override
  Domain<T> without(List<T> values) {
    return new WrittenAs<>(domain.without(values), form);
  }
}
