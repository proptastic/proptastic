package io.proptastic.core;

import io.proptastic.Internal;
import java.lang.reflect.RecordComponent;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;

/**
 * JSON for a model's protocol (decision 33): a line read into Java's own values (objects as maps,
 * arrays as lists, whole numbers as {@code Long}, or {@code BigInteger} past 64 bits, others as
 * {@code Double}), and a value made comparable with one ({@link #plain}): ints as longs, records as
 * maps of their components, a sealed interface's record tagged by its name, enums by name, sets as
 * sets. {@link #same} compares a model's answer with the code's.
 */
@Internal
public final class Json {
  private static final BigInteger LONG_MIN = BigInteger.valueOf(Long.MIN_VALUE);
  private static final BigInteger LONG_MAX = BigInteger.valueOf(Long.MAX_VALUE);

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

  /**
   * {@code value} as a model's answer is read: what {@link #read} gives for its JSON, but a set
   * stays a set, so {@link #same} compares it as one. A sealed interface's record is a variant of a
   * sum type, an object of one member, its name, holding its components; with none, its name.
   */
  public static @Nullable Object plain(@Nullable Object value) {
    return plain(value, true);
  }

  /**
   * {@code value} as {@link #plain} gives it, but a variant is its components alone: data for a
   * TLA+ state, which has no sum types to tag.
   */
  public static @Nullable Object untagged(@Nullable Object value) {
    return plain(value, false);
  }

  /**
   * Whether the model's answer, as {@link #read} gives it, is the code's, as {@link #plain} gives
   * it: equal, but where the code's is a set, the model's array holds the same members in any
   * order.
   */
  public static boolean same(@Nullable Object model, @Nullable Object code) {
    if (code instanceof Set<?> members && model instanceof List<?> said) {
      return said.stream().allMatch(one -> members.stream().anyMatch(member -> same(one, member)))
          && members.stream().allMatch(member -> said.stream().anyMatch(one -> same(one, member)));
    }
    if (code instanceof List<?> items && model instanceof List<?> said) {
      return items.size() == said.size()
          && IntStream.range(0, items.size()).allMatch(at -> same(said.get(at), items.get(at)));
    }
    if (code instanceof Map<?, ?> fields && model instanceof Map<?, ?> said) {
      return fields.keySet().equals(said.keySet())
          && fields.keySet().stream().allMatch(key -> same(said.get(key), fields.get(key)));
    }
    return Objects.equals(model, code);
  }

  private static @Nullable Object plain(@Nullable Object value, boolean tagged) {
    if (value == null) {
      return null;
    }
    var scalar = scalar(value);
    if (scalar.isPresent()) {
      return scalar.get();
    }
    if (value instanceof Optional<?> optional) {
      return optional.map(present -> plain(present, tagged)).orElse(null);
    }
    var items = sequence(value);
    if (items != null) {
      return items(items, tagged);
    }
    if (value instanceof Map<?, ?> map) {
      var out = new LinkedHashMap<String, @Nullable Object>();
      map.forEach((key, entry) -> out.put(String.valueOf(key), plain(entry, tagged)));
      return out;
    }
    if (value instanceof Record record) {
      return tagged && variant(record) ? tag(record) : components(record, tagged);
    }
    // a date, a time, a length or a zone as ISO 8601 writes it, as each type's toString does
    return value.toString();
  }

  /** A collection's items, or a primitive array's elements, boxed; null for anything else. */
  private static @Nullable Iterable<?> sequence(Object value) {
    if (value instanceof Iterable<?> items) {
      return items;
    }
    return value.getClass().isArray() ? Scalars.elements(value) : null;
  }

  /** A set's members as a set, so it's compared as one; any other collection's items in order. */
  private static Collection<@Nullable Object> items(Iterable<?> items, boolean tagged) {
    Collection<@Nullable Object> out =
        items instanceof Set<?> ? new LinkedHashSet<>() : new ArrayList<>();
    items.forEach(item -> out.add(plain(item, tagged)));
    return out;
  }

  /**
   * A string or boolean as it is, a whole number as a {@code long}, or a {@code BigInteger} past 64
   * bits, another as a {@code double}.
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
    if (value instanceof BigInteger whole) {
      return Optional.of(whole(whole));
    }
    if (value instanceof Number number) {
      return Optional.of(number.doubleValue());
    }
    return value instanceof Enum<?> constant ? Optional.of(constant.name()) : Optional.empty();
  }

  /** A whole number as one type: a {@code long} where it fits, so 5 is 5 however it came. */
  private static Object whole(BigInteger whole) {
    boolean fits = whole.compareTo(LONG_MIN) >= 0 && whole.compareTo(LONG_MAX) <= 0;
    return fits ? (Object) whole.longValueExact() : whole;
  }

  /** Whether {@code record} is a variant of a sum type: it implements a sealed interface. */
  private static boolean variant(Record record) {
    return Arrays.stream(record.getClass().getInterfaces()).anyMatch(Class::isSealed);
  }

  /** {@code {"Deposit": {"amount": 5}}}, or {@code "Empty"} for a variant without components. */
  private static Object tag(Record record) {
    var name = record.getClass().getSimpleName();
    if (record.getClass().getRecordComponents().length == 0) {
      return name;
    }
    var out = new LinkedHashMap<String, @Nullable Object>();
    out.put(name, components(record, true));
    return out;
  }

  private static Map<String, @Nullable Object> components(Record record, boolean tagged) {
    var out = new LinkedHashMap<String, @Nullable Object>();
    for (RecordComponent component : record.getClass().getRecordComponents()) {
      try {
        var accessor = component.getAccessor();
        accessor.setAccessible(true);
        out.put(component.getName(), plain(accessor.invoke(record), tagged));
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
    return digits.matches("-?\\d+") ? whole(new BigInteger(digits)) : Double.parseDouble(digits);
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
        Plain.format("not JSON: expected %s at %d of %s", expected, at, text));
  }
}
