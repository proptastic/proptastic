package io.proptastic.core;

import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Values as a failure names them, twice over:
 *
 * <ul>
 *   <li>{@link #of}, for people: {@code xs = [0, 0]}, {@code new Trade("|", 5L, Side.BUY)};
 *   <li>{@link #source}, as Java source to paste into {@code .example(…)}: {@code List.of(0, 0)}. A
 *       value proptastic can't spell, or one holding such a value, has none.
 * </ul>
 *
 * Both use Java's literals: {@code "a\n"}, {@code 0L}, {@code Integer.MIN_VALUE}, {@code
 * Double.NaN}.
 */
public final class Show {
  private Show() {}

  /** For people: lists and sets in brackets, maps as {@code {k=v}}, the rest as source. */
  public static String of(Object value) {
    if (value instanceof List<?> || value instanceof Set<?>) {
      return ((Collection<?>) value)
          .stream().map(Show::of).collect(Collectors.joining(", ", "[", "]"));
    }
    if (value instanceof Map<?, ?> map) {
      return map.entrySet().stream()
          .map(entry -> of(entry.getKey()) + "=" + of(entry.getValue()))
          .collect(Collectors.joining(", ", "{", "}"));
    }
    if (value instanceof Optional<?> optional) {
      return optional.map(inner -> "Optional.of(" + of(inner) + ")").orElse("Optional.empty()");
    }
    if (value instanceof Record record) {
      return "new "
          + constructor(record)
          + join(components(record).stream().map(Show::of).toList());
    }
    return scalar(value).orElseGet(() -> String.valueOf(value));
  }

  /** As Java source, or empty if the value, or anything in it, has no source form. */
  public static Optional<String> source(Object value) {
    if (value instanceof List<?> list) {
      return all(list).map(items -> "List.of" + join(items));
    }
    if (value instanceof Set<?> set) {
      return all(set).map(items -> "Set.of" + join(items));
    }
    if (value instanceof Map<?, ?> map) {
      return mapSource(map);
    }
    if (value instanceof Optional<?> optional) {
      return optional.isEmpty()
          ? Optional.of("Optional.empty()")
          : source(optional.get()).map(inner -> "Optional.of(" + inner + ")");
    }
    if (value instanceof Record record) {
      return all(components(record)).map(items -> "new " + constructor(record) + join(items));
    }
    return scalar(value);
  }

  /** {@code Map.of(k1, v1, …)}, or {@code Map.ofEntries(…)} past the ten pairs Map.of takes. */
  private static Optional<String> mapSource(Map<?, ?> map) {
    var flat = new ArrayList<Object>();
    map.forEach(
        (key, entryValue) -> {
          flat.add(key);
          flat.add(entryValue);
        });
    return all(flat).map(items -> map.size() <= 10 ? "Map.of" + join(items) : entries(items));
  }

  private static Optional<String> scalar(Object value) {
    if (value == null) {
      return Optional.of("null");
    }
    if (value instanceof String text) {
      return Optional.of(quoted(text));
    }
    if (value instanceof Boolean) {
      return Optional.of(value.toString());
    }
    if (value instanceof Enum<?> constant) {
      return Optional.of(constant.getDeclaringClass().getSimpleName() + "." + constant.name());
    }
    return number(value);
  }

  private static Optional<String> number(Object value) {
    if (value instanceof Integer number) {
      return Optional.of(number == Integer.MIN_VALUE ? "Integer.MIN_VALUE" : number.toString());
    }
    if (value instanceof Long number) {
      return Optional.of(number == Long.MIN_VALUE ? "Long.MIN_VALUE" : number + "L");
    }
    if (value instanceof Double number) {
      return Optional.of(doubleLiteral(number));
    }
    return Optional.empty();
  }

  private static String doubleLiteral(Double number) {
    if (number.isNaN()) {
      return "Double.NaN";
    }
    if (number.isInfinite()) {
      return number > 0 ? "Double.POSITIVE_INFINITY" : "Double.NEGATIVE_INFINITY";
    }
    return number.toString();
  }

  private static Optional<List<String>> all(Collection<?> values) {
    var out = new ArrayList<String>();
    for (var value : values) {
      var said = source(value);
      if (said.isEmpty()) {
        return Optional.empty();
      }
      out.add(said.get());
    }
    return Optional.of(out);
  }

  private static String entries(List<String> items) {
    var entries = new ArrayList<String>();
    for (int i = 0; i < items.size(); i += 2) {
      entries.add("Map.entry(" + items.get(i) + ", " + items.get(i + 1) + ")");
    }
    return "Map.ofEntries" + join(entries);
  }

  private static String join(List<String> items) {
    return "(" + String.join(", ", items) + ")";
  }

  private static String constructor(Record record) {
    var type = record.getClass();
    return type.getSimpleName() + (type.getTypeParameters().length > 0 ? "<>" : "");
  }

  private static List<Object> components(Record record) {
    return Arrays.stream(record.getClass().getRecordComponents())
        .map(component -> read(component, record))
        .toList();
  }

  private static Object read(RecordComponent component, Record record) {
    try {
      var accessor = component.getAccessor();
      accessor.setAccessible(true);
      return accessor.invoke(record);
    } catch (ReflectiveOperationException e) {
      return new Object(); // which has no source form
    }
  }

  /**
   * {@code text} as a Java string literal: quotes, backslashes and controls escaped, and the
   * invisible ones too (format characters such as U+202E, separators, lone surrogates), so a drawn
   * string can't reorder or hide what a person or an agent reads.
   */
  public static String quoted(String text) {
    var out = new StringBuilder("\"");
    text.codePoints().forEach(point -> append(out, point));
    return out.append('"').toString();
  }

  private static void append(StringBuilder out, int point) {
    switch (point) {
      case '"' -> out.append("\\\"");
      case '\\' -> out.append("\\\\");
      case '\n' -> out.append("\\n");
      case '\t' -> out.append("\\t");
      case '\r' -> out.append("\\r");
      default -> {
        if (invisible(point)) {
          // as escapes, which a reader can see and javac can read
          for (char unit : Character.toChars(point)) {
            out.append(String.format("\\u%04x", (int) unit));
          }
        } else {
          out.appendCodePoint(point);
        }
      }
    }
  }

  /** A control, format or separator character, a lone surrogate, or one Unicode hasn't defined. */
  private static boolean invisible(int point) {
    int type = Character.getType(point);
    return point < 32
        || point == 127
        || !Character.isDefined(point)
        || type == Character.PRIVATE_USE
        || type == Character.FORMAT
        || type == Character.LINE_SEPARATOR
        || type == Character.PARAGRAPH_SEPARATOR
        || type == Character.SURROGATE;
  }
}
