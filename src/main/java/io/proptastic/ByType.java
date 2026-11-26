package io.proptastic;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.lang.reflect.WildcardType;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * {@code any(T.class)}: a domain found from a type by reflection. Primitives and their boxes,
 * strings, enums, and records component by component, with {@code List}, {@code Set}, {@code Map}
 * and {@code Optional} components drawn from their type arguments.
 */
final class ByType {
  private ByType() {}

  static Domain<?> of(Type type) {
    if (type instanceof WildcardType wildcard) {
      return of(wildcard.getUpperBounds()[0]);
    }
    if (type instanceof ParameterizedType parameterized) {
      var raw = (Class<?>) parameterized.getRawType();
      Type[] args = parameterized.getActualTypeArguments();
      if (raw == List.class) {
        return Proptastic.lists(of(args[0]));
      }
      if (raw == Set.class) {
        return Proptastic.sets(of(args[0]));
      }
      if (raw == Map.class) {
        return Proptastic.maps(of(args[0]), of(args[1]));
      }
      if (raw == Optional.class) {
        return Proptastic.optionals(of(args[0]));
      }
      return of(raw);
    }
    if (!(type instanceof Class<?> raw)) {
      throw new IllegalArgumentException("can't draw a " + type.getTypeName());
    }
    if (raw == int.class || raw == Integer.class) {
      return Proptastic.integers();
    }
    if (raw == long.class || raw == Long.class) {
      return Proptastic.longs();
    }
    if (raw == double.class || raw == Double.class) {
      return Proptastic.doubles();
    }
    if (raw == boolean.class || raw == Boolean.class) {
      return Proptastic.booleans();
    }
    if (raw == String.class) {
      return Proptastic.strings();
    }
    if (raw.isEnum()) {
      return Proptastic.elements(raw.getEnumConstants());
    }
    if (raw.isRecord()) {
      return record(raw.asSubclass(Record.class));
    }
    if (raw == List.class || raw == Set.class || raw == Map.class || raw == Optional.class) {
      throw new IllegalArgumentException(
          "a raw "
              + raw.getSimpleName()
              + " can't be drawn: say its element type, or use "
              + raw.getSimpleName().toLowerCase(Locale.ROOT)
              + "s(…)");
    }
    throw new IllegalArgumentException(
        "no domain for "
            + raw.getName()
            + ": combine one with domain(…, constructor) or domain(source -> …)");
  }

  /** A record, each component drawn as its type says, in order. */
  private static <R extends Record> Domain<R> record(Class<R> type) {
    RecordComponent[] components = type.getRecordComponents();
    var domains = new Domain<?>[components.length];
    var types = new Class<?>[components.length];
    for (int i = 0; i < components.length; i++) {
      domains[i] = of(components[i].getGenericType());
      types[i] = components[i].getType();
    }
    Constructor<R> constructor;
    try {
      constructor = type.getDeclaredConstructor(types);
      constructor.setAccessible(true);
    } catch (NoSuchMethodException e) {
      throw new IllegalStateException("no canonical constructor for " + type.getName(), e);
    }
    var shape =
        "record("
            + type.getName()
            + ":"
            + String.join(",", java.util.Arrays.stream(domains).map(Domain::shape).toList())
            + ")";
    return Domain.of(
        shape,
        d -> {
          var args = new Object[domains.length];
          for (int i = 0; i < args.length; i++) {
            args[i] = d.draw(domains[i]);
          }
          try {
            return constructor.newInstance(args);
          } catch (InvocationTargetException e) {
            // a compact constructor refused the values: an input the property isn't about
            throw new Source.Rejected(
                type.getSimpleName() + "'s constructor",
                type.getSimpleName() + " refused " + e.getCause());
          } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
          }
        });
  }
}
