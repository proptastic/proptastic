package io.proptastic.commands;

import io.proptastic.core.Json;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * A JSON object the library wrote, read by the library's own reader, its fields typed as a reader
 * of v1 takes them: a field it doesn't know is ignored, and one it needs and lacks, or of the wrong
 * type, refuses the object with an {@link IllegalArgumentException} that names the field.
 */
record Fields(Map<?, ?> map) {
  /** The object {@code text} holds. */
  static Fields read(String text) {
    if (Json.read(text.strip()) instanceof Map<?, ?> object) {
      return new Fields(object);
    }
    throw new IllegalArgumentException("it isn't a JSON object");
  }

  /** The field {@code name}'s object, if it has one. */
  Optional<Fields> object(String name) {
    return map.get(name) instanceof Map<?, ?> object
        ? Optional.of(new Fields(object))
        : Optional.empty();
  }

  /** The field {@code name}'s objects, which it must have. */
  List<Fields> objects(String name) {
    if (!(map.get(name) instanceof List<?> items)) {
      throw lacks(name, "an array");
    }
    var objects = new ArrayList<Fields>();
    for (var item : items) {
      if (!(item instanceof Map<?, ?> object)) {
        throw lacks(name, "an array of objects");
      }
      objects.add(new Fields(object));
    }
    return objects;
  }

  /** The field {@code name}'s objects, when it has them. */
  Optional<List<Fields>> objectsIfThere(String name) {
    return map.get(name) == null ? Optional.empty() : Optional.of(objects(name));
  }

  /** The field {@code name}'s strings, none when it has no array of them. */
  List<String> strings(String name) {
    if (!(map.get(name) instanceof List<?> items)) {
      return List.of();
    }
    return items.stream().filter(String.class::isInstance).map(String.class::cast).toList();
  }

  /** The field {@code name}'s whole numbers by key, none when it has no object of them. */
  Map<String, Long> counts(String name) {
    var counted = new LinkedHashMap<String, Long>();
    object(name)
        .ifPresent(
            object ->
                object.map.forEach(
                    (label, count) -> {
                      if (count instanceof Long whole) {
                        counted.put(String.valueOf(label), whole);
                      }
                    }));
    return counted;
  }

  Optional<String> text(String name) {
    return map.get(name) instanceof String text ? Optional.of(text) : Optional.empty();
  }

  /** A string the object must have. */
  String needed(String name) {
    return text(name).orElseThrow(() -> lacks(name, "a string"));
  }

  /** A string the object must have, one of {@code allowed}. */
  String oneOf(String name, Set<String> allowed) {
    var said = needed(name);
    if (!allowed.contains(said)) {
      throw new IllegalArgumentException("its " + name + " `" + said + "` isn't one it knows");
    }
    return said;
  }

  /** A whole number, not negative, the object may have. */
  Optional<Long> number(String name) {
    var value = map.get(name);
    if (value == null) {
      return Optional.empty();
    }
    if (value instanceof Long whole && whole >= 0) {
      return Optional.of(whole);
    }
    throw lacks(name, "a whole number");
  }

  /** A whole number, not negative, the object must have. */
  long whole(String name) {
    return number(name).orElseThrow(() -> lacks(name, "a whole number"));
  }

  /** A number the object must have. */
  double decimal(String name) {
    if (map.get(name) instanceof Number number) {
      return number.doubleValue();
    }
    throw lacks(name, "a number");
  }

  /** A flag the object must have. */
  boolean flag(String name) {
    if (map.get(name) instanceof Boolean flag) {
      return flag;
    }
    throw lacks(name, "true or false");
  }

  @Nullable Object raw(String name) {
    return map.get(name);
  }

  private static IllegalArgumentException lacks(String name, String what) {
    return new IllegalArgumentException("its " + name + " isn't " + what);
  }
}
