package io.proptastic.commands;

import io.proptastic.core.Json;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * A JSON object the library wrote, read by the library's own reader, its fields typed as a reader
 * of v1 takes them: a field it doesn't know is ignored, one it needs and lacks refuses the object.
 */
record Fields(Map<?, ?> map) {
  /** The object {@code line} holds; throws {@link IllegalArgumentException} for anything else. */
  static Fields read(String line) {
    var value = Json.read(line.strip());
    if (value instanceof Map<?, ?> object) {
      return new Fields(object);
    }
    throw new IllegalArgumentException("it isn't a JSON object");
  }

  /** The field {@code name}'s object, if it is one. */
  Optional<Fields> object(String name) {
    return map.get(name) instanceof Map<?, ?> object
        ? Optional.of(new Fields(object))
        : Optional.empty();
  }

  /** The field {@code name}'s objects, none when it isn't an array. */
  List<Fields> objects(String name) {
    if (!(map.get(name) instanceof List<?> items)) {
      return List.of();
    }
    return items.stream()
        .filter(Map.class::isInstance)
        .map(item -> new Fields((Map<?, ?>) item))
        .toList();
  }

  /** The field {@code name}'s strings, none when it isn't an array of them. */
  List<String> strings(String name) {
    if (!(map.get(name) instanceof List<?> items)) {
      return List.of();
    }
    return items.stream().filter(String.class::isInstance).map(String.class::cast).toList();
  }

  Optional<String> text(String name) {
    return map.get(name) instanceof String text ? Optional.of(text) : Optional.empty();
  }

  /** A string the object must have. */
  String needed(String name) {
    return text(name).orElseThrow(() -> new IllegalArgumentException("it has no " + name));
  }

  Optional<Long> number(String name) {
    return map.get(name) instanceof Number number
        ? Optional.of(number.longValue())
        : Optional.empty();
  }

  long count(String name) {
    return number(name).orElse(0L);
  }

  Optional<Double> decimal(String name) {
    return map.get(name) instanceof Number number
        ? Optional.of(number.doubleValue())
        : Optional.empty();
  }

  boolean flag(String name) {
    return Boolean.TRUE.equals(map.get(name));
  }

  @Nullable Object raw(String name) {
    return map.get(name);
  }
}
