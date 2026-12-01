package io.proptastic.core;

import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * JSON for a model's protocol: a line read into Java's own values (objects as maps, arrays as
 * lists, whole numbers as {@code Long}, others as {@code Double}), and a value made comparable with
 * one ({@link #plain}): ints as longs, records as maps of their components, enums by name.
 */
public final class Json {
  private final String text;
  private int at;

  private Json(String text) {
    this.text = text;
  }

  /** The value {@code line} holds; throws {@link IllegalArgumentException} if it isn't JSON. */
  public static @Nullable Object read(String line) {
    var json = new Json(line);
    var value = json.value();
    json.space();
    if (json.at != line.length()) {
      throw json.wrong("the end of the line");
    }
    return value;
  }

  /** {@code value} as a model's answer is read: what {@link #read} gives for its JSON. */
  public static @Nullable Object plain(@Nullable Object value) {
    if (value == null) {
      return null;
    }
    var scalar = scalar(value);
    if (scalar.isPresent()) {
      return scalar.get();
    }
    if (value instanceof Optional<?> optional) {
      return optional.map(Json::plain).orElse(null);
    }
    if (value instanceof Iterable<?> items) {
      return list(items);
    }
    if (value instanceof Map<?, ?> map) {
      return object(map);
    }
    return value instanceof Record record ? components(record) : value.toString();
  }

  /**
   * A string or boolean as it is, a whole number as a {@code long}, another as a {@code double}.
   */
  private static Optional<Object> scalar(Object value) {
    if (value instanceof String || value instanceof Boolean) {
      return Optional.of(value);
    }
    if (value instanceof Integer
        || value instanceof Long
        || value instanceof Short
        || value instanceof Byte) {
      return Optional.of(((Number) value).longValue());
    }
    if (value instanceof Number number) {
      return Optional.of(number.doubleValue());
    }
    return value instanceof Enum<?> constant ? Optional.of(constant.name()) : Optional.empty();
  }

  private static List<@Nullable Object> list(Iterable<?> items) {
    var out = new ArrayList<@Nullable Object>();
    items.forEach(item -> out.add(plain(item)));
    return out;
  }

  private static Map<String, @Nullable Object> object(Map<?, ?> map) {
    var out = new LinkedHashMap<String, @Nullable Object>();
    map.forEach((key, entry) -> out.put(String.valueOf(key), plain(entry)));
    return out;
  }

  private static Map<String, @Nullable Object> components(Record record) {
    var out = new LinkedHashMap<String, @Nullable Object>();
    for (RecordComponent component : record.getClass().getRecordComponents()) {
      try {
        var accessor = component.getAccessor();
        accessor.setAccessible(true);
        out.put(component.getName(), plain(accessor.invoke(record)));
      } catch (ReflectiveOperationException e) {
        throw new IllegalStateException("couldn't read " + component.getName(), e);
      }
    }
    return out;
  }

  private @Nullable Object value() {
    space();
    if (at >= text.length()) {
      throw wrong("a value");
    }
    char next = text.charAt(at);
    return switch (next) {
      case '{' -> object();
      case '[' -> array();
      case '"' -> string();
      case 't' -> word("true", true);
      case 'f' -> word("false", false);
      case 'n' -> word("null", null);
      default -> number();
    };
  }

  private Map<String, @Nullable Object> object() {
    var out = new LinkedHashMap<String, @Nullable Object>();
    at++;
    space();
    if (peek('}')) {
      return out;
    }
    do {
      space();
      var key = string();
      space();
      expect(':');
      out.put(key, value());
      space();
    } while (peek(','));
    expect('}');
    return out;
  }

  private List<@Nullable Object> array() {
    var out = new ArrayList<@Nullable Object>();
    at++;
    space();
    if (peek(']')) {
      return out;
    }
    do {
      out.add(value());
      space();
    } while (peek(','));
    expect(']');
    return out;
  }

  private String string() {
    expect('"');
    var out = new StringBuilder();
    while (at < text.length() && text.charAt(at) != '"') {
      char next = text.charAt(at++);
      if (next == '\\' && at < text.length()) {
        out.append(escaped(text.charAt(at++)));
      } else {
        out.append(next);
      }
    }
    expect('"');
    return out.toString();
  }

  private String escaped(char code) {
    return switch (code) {
      case 'n' -> "\n";
      case 't' -> "\t";
      case 'r' -> "\r";
      case 'b' -> "\b";
      case 'f' -> "\f";
      case 'u' -> {
        var hex = text.substring(at, Math.min(at + 4, text.length()));
        at += 4;
        yield String.valueOf((char) Integer.parseInt(hex, 16));
      }
      default -> String.valueOf(code);
    };
  }

  private Object number() {
    int start = at;
    while (at < text.length() && "+-0123456789.eE".indexOf(text.charAt(at)) >= 0) {
      at++;
    }
    var digits = text.substring(start, at);
    if (digits.isEmpty()) {
      throw wrong("a value");
    }
    return digits.matches("-?\\d+") ? (Object) Long.parseLong(digits) : Double.parseDouble(digits);
  }

  private @Nullable Object word(String word, @Nullable Object value) {
    if (!text.startsWith(word, at)) {
      throw wrong(word);
    }
    at += word.length();
    return value;
  }

  private void space() {
    while (at < text.length() && Character.isWhitespace(text.charAt(at))) {
      at++;
    }
  }

  private boolean peek(char wanted) {
    if (at < text.length() && text.charAt(at) == wanted) {
      at++;
      return true;
    }
    return false;
  }

  private void expect(char wanted) {
    if (!peek(wanted)) {
      throw wrong("'" + wanted + "'");
    }
  }

  private IllegalArgumentException wrong(String expected) {
    return new IllegalArgumentException(
        "not JSON: expected %s at %d of %s".formatted(expected, at, text));
  }
}
