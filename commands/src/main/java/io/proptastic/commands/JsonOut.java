package io.proptastic.commands;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * JSON as the CLI writes it, so a line a plugin writes is the CLI's byte for byte: an object's keys
 * in the order they were put, as the CLI keeps them; a string with only the quote, the backslash
 * and the controls below U+0020 escaped, those with no short form as a six-character escape in
 * lower-case hex; and no space.
 */
final class JsonOut {
  private JsonOut() {}

  /** Strings in order of their code points, as UTF-8's bytes sort. */
  static final Comparator<String> BY_CODE_POINT = Reasons.BY_CODE_POINT;

  /** An object of {@code pairs}, each a key then its value, its keys in that order. */
  static Map<String, @Nullable Object> object(@Nullable Object... pairs) {
    var object = new LinkedHashMap<String, @Nullable Object>();
    for (int at = 0; at < pairs.length; at += 2) {
      object.put(String.valueOf(pairs[at]), pairs[at + 1]);
    }
    return object;
  }

  /** {@code value}: a map, a list, a string, a number, a flag, an {@link Optional} or null. */
  static String write(@Nullable Object value) {
    var writer = new Writer(false);
    writer.value(value, "\n");
    return writer.out.toString();
  }

  /** {@code value} laid out a key or an item a line, set in two spaces a level, as the CLI does. */
  static String pretty(@Nullable Object value) {
    var writer = new Writer(true);
    writer.value(value, "\n");
    return writer.out.toString();
  }

  /** What's written so far, and whether it's laid out. */
  private static final class Writer {
    private final StringBuilder out = new StringBuilder();
    private final boolean pretty;

    Writer(boolean pretty) {
      this.pretty = pretty;
    }

    /** Writes {@code value}, its items set in from {@code line}, a line break and the indent. */
    void value(@Nullable Object value, String line) {
      var plain = value instanceof Optional<?> optional ? optional.orElse(null) : value;
      if (plain instanceof Map<?, ?> map) {
        var entries = new ArrayList<Map.Entry<?, ?>>(map.entrySet());
        container("{}", entries.size(), line, (index, inner) -> entry(entries.get(index), inner));
      } else if (plain instanceof List<?> list) {
        container("[]", list.size(), line, (index, inner) -> value(list.get(index), inner));
      } else if (plain instanceof String text) {
        string(out, text);
      } else if (plain instanceof Double decimal) {
        out.append(decimal(decimal));
      } else {
        out.append(plain);
      }
    }

    private void entry(Map.Entry<?, ?> entry, String line) {
      string(out, String.valueOf(entry.getKey()));
      out.append(pretty ? ": " : ":");
      value(entry.getValue(), line);
    }

    private void container(String brackets, int size, String line, Item item) {
      out.append(brackets.charAt(0));
      var inner = line + "  ";
      for (int index = 0; index < size; index++) {
        out.append(index == 0 ? "" : ",").append(pretty ? inner : "");
        item.write(index, inner);
      }
      out.append(pretty && size > 0 ? line : "").append(brackets.charAt(1));
    }
  }

  /** What a container writes of its item {@code index}, its own items set in from {@code line}. */
  private interface Item {
    void write(int index, String line);
  }

  private static void string(StringBuilder out, String text) {
    out.append('"');
    for (int at = 0; at < text.length(); at++) {
      char character = text.charAt(at);
      switch (character) {
        case '"' -> out.append("\\\"");
        case '\\' -> out.append("\\\\");
        case '\n' -> out.append("\\n");
        case '\r' -> out.append("\\r");
        case '\t' -> out.append("\\t");
        case '\b' -> out.append("\\b");
        case '\f' -> out.append("\\f");
        default ->
            out.append(
                character < 0x20
                    ? "\\u00"
                        + Character.forDigit(character >> 4, 16)
                        + Character.forDigit(character & 0xf, 16)
                    : String.valueOf(character));
      }
    }
    out.append('"');
  }

  /**
   * A decimal as the CLI writes one, in its shortest digits: {@code 7.0}, {@code 0.015169}, {@code
   * 12345678.0}, and past them {@code 1e-7} or {@code 1.5e16}.
   */
  static String decimal(double decimal) {
    if (Double.isNaN(decimal) || Double.isInfinite(decimal)) {
      return "null";
    }
    if (decimal == 0) {
      return (1 / decimal < 0 ? "-" : "") + "0.0";
    }
    var shortest = new BigDecimal(Double.toString(Math.abs(decimal))).stripTrailingZeros();
    var digits = shortest.unscaledValue().toString();
    int point = digits.length() - shortest.scale();
    return (decimal < 0 ? "-" : "") + laidOut(digits, point);
  }

  /** {@code digits} with the decimal point {@code point} digits in, as the CLI lays them out. */
  private static String laidOut(String digits, int point) {
    int length = digits.length();
    if (length <= point && point <= 16) {
      return digits + "0".repeat(point - length) + ".0";
    }
    if (0 < point && point <= 16) {
      return digits.substring(0, point) + "." + digits.substring(point);
    }
    if (-5 < point && point <= 0) {
      return "0." + "0".repeat(-point) + digits;
    }
    var mantissa = length == 1 ? digits : digits.charAt(0) + "." + digits.substring(1);
    return mantissa + "e" + (point - 1);
  }
}
