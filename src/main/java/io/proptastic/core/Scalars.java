package io.proptastic.core;

import java.lang.reflect.Array;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The scalars past {@code int}, {@code long} and {@code double} as Java source (decision 84): a
 * {@code byte} cast, {@code (byte) -1}, as a call can't take an {@code int} for it; {@code (short)
 * 7}, {@code 'a'}, {@code 1.5f}, {@code new BigInteger("…")}, a byte string in hex, {@code
 * HexFormat.of().parseHex("cafe")} (decision 93), and any other primitive array, {@code new int[]
 * {1, -1}}.
 */
final class Scalars {
  private Scalars() {}

  static Optional<String> source(Object value) {
    if (value instanceof Byte number) {
      return Optional.of("(byte) " + number);
    }
    if (value instanceof Short number) {
      return Optional.of("(short) " + number);
    }
    if (value instanceof Character character) {
      return Optional.of(character(character));
    }
    if (value instanceof Float number) {
      return Optional.of(floatLiteral(number));
    }
    if (value instanceof BigInteger whole) {
      return Optional.of("new BigInteger(\"" + whole + "\")");
    }
    if (value instanceof BigDecimal decimal) {
      return Optional.of("new BigDecimal(\"" + decimal + "\")");
    }
    if (value instanceof UUID uuid) {
      return Optional.of("UUID.fromString(\"" + uuid + "\")");
    }
    return Optional.empty();
  }

  /** {@code 'a'}, a {@code char} literal, its quote and anything unseen escaped. */
  static String character(char character) {
    if (character == '\'') {
      return "'\\''";
    }
    if (character == '"') {
      return "'\"'";
    }
    var quoted = Show.quoted(String.valueOf(character));
    return "'" + quoted.substring(1, quoted.length() - 1) + "'";
  }

  private static String floatLiteral(Float number) {
    if (number.isNaN()) {
      return "Float.NaN";
    }
    if (number.isInfinite()) {
      return number > 0 ? "Float.POSITIVE_INFINITY" : "Float.NEGATIVE_INFINITY";
    }
    return number + "f";
  }

  /** A primitive array's elements, boxed, in order. */
  static List<Object> elements(Object array) {
    var items = new ArrayList<Object>();
    for (int at = 0; at < Array.getLength(array); at++) {
      items.add(Array.get(array, at));
    }
    return items;
  }

  /**
   * {@code new short[] {1, -1}}: an array of a primitive type, each element as an initializer takes
   * it, where a constant {@code int} fits a {@code short} or {@code char} unasked; a byte string in
   * hex.
   */
  static Optional<String> arraySource(Object array) {
    if (array instanceof byte[] bytes) {
      return Optional.of(hex(bytes));
    }
    var component = array.getClass().getComponentType();
    if (!component.isPrimitive()) {
      return Optional.empty();
    }
    var items =
        elements(array).stream()
            .map(
                item ->
                    item instanceof Byte || item instanceof Short ? item.toString() : element(item))
            .collect(Collectors.joining(", "));
    return Optional.of("new " + component.getName() + "[] {" + items + "}");
  }

  /**
   * {@code HexFormat.of().parseHex("cafebabe0000")}: a byte string as its bytes in hex, two
   * lower-case digits each, which reads as the bytes are and compiles where it's pasted (decision
   * 93), where {@code new byte[] {-54, -2}} shows them signed.
   */
  static Optional<String> hex(Object value) {
    return value instanceof byte[] bytes ? Optional.of(hex(bytes)) : Optional.empty();
  }

  /** {@link #hex(Object)} of a byte string. */
  static String hex(byte[] bytes) {
    return "HexFormat.of().parseHex(\"" + HexFormat.of().formatHex(bytes) + "\")";
  }

  private static String element(Object item) {
    return Show.source(item).orElseThrow();
  }
}
