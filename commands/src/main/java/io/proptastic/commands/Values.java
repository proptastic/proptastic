package io.proptastic.commands;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * A JSON value as the reports read it back, a field at a time, a missing field or the wrong type
 * read as nothing: maps, lists, strings, numbers and flags, an {@link Optional} as what it holds.
 */
final class Values {
  private Values() {}

  /** The field {@code key} of {@code value}, when it's an object that has one. */
  static @Nullable Object at(@Nullable Object value, String key) {
    var plain = plain(value);
    return plain instanceof Map<?, ?> map ? plain(map.get(key)) : null;
  }

  /** {@code value}, an {@link Optional} as what it holds. */
  static @Nullable Object plain(@Nullable Object value) {
    return value instanceof Optional<?> optional ? optional.orElse(null) : value;
  }

  /** A string's text, or nothing. */
  static String text(@Nullable Object value) {
    return plain(value) instanceof String text ? text : "";
  }

  /**
   * A report's property as people read it: its {@code name}, then its {@code displayName}, quoted,
   * when it has one (decision 180).
   */
  static String named(@Nullable Object property) {
    return text(at(property, "name"))
        + string(at(property, "displayName"))
            .map(shown -> " (" + io.proptastic.core.Show.quoted(shown) + ")")
            .orElse("");
  }

  static Optional<String> string(@Nullable Object value) {
    return plain(value) instanceof String text ? Optional.of(text) : Optional.empty();
  }

  /** A whole number, not negative, when it's one. */
  static Optional<Long> whole(@Nullable Object value) {
    return plain(value) instanceof Number number
            && !(number instanceof Double)
            && number.longValue() >= 0
        ? Optional.of(number.longValue())
        : Optional.empty();
  }

  static Optional<Double> decimal(@Nullable Object value) {
    return plain(value) instanceof Number number
        ? Optional.of(number.doubleValue())
        : Optional.empty();
  }

  static List<?> list(@Nullable Object value) {
    return plain(value) instanceof List<?> list ? list : List.of();
  }

  static Optional<Map<?, ?>> object(@Nullable Object value) {
    return plain(value) instanceof Map<?, ?> map ? Optional.of(map) : Optional.empty();
  }

  /** {@code value} as the CLI shows a JSON value in text: a string quoted, as JSON writes it. */
  static String shown(@Nullable Object value) {
    return JsonOut.write(plain(value));
  }
}
