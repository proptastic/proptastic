package io.proptastic.core;

import io.proptastic.Internal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * A TLA+ value as TLC prints it, read into Java's own: a number as a {@code Long}, a string or a
 * model value as a {@code String}, {@code TRUE} and {@code FALSE} as booleans, a sequence {@code
 * <<…>>} as a list, a set as a set, and a function {@code (a :> 1 @@ b :> 2)} or a record {@code [a
 * |-> 1]} as a map.
 */
@Internal
public final class TlaValue {
  private final String text;
  private int at;

  private TlaValue(String text) {
    this.text = text;
  }

  /** The value {@code text} prints. */
  public static Object read(String text) {
    var reader = new TlaValue(text);
    var value = reader.value();
    reader.space();
    if (reader.at != text.length()) {
      throw reader.wrong("the end");
    }
    return value;
  }

  private Object value() {
    space();
    if (text.startsWith("<<", at)) {
      at += 2;
      return items(">>");
    }
    char next = at < text.length() ? text.charAt(at) : '\0';
    return switch (next) {
      case '{' -> {
        at++;
        yield new LinkedHashSet<>(items("}"));
      }
      case '(' -> function();
      case '[' -> record();
      case '"' -> string();
      default -> word();
    };
  }

  private List<Object> items(String close) {
    var out = new ArrayList<Object>();
    space();
    if (text.startsWith(close, at)) {
      at += close.length();
      return out;
    }
    do {
      out.add(value());
      space();
    } while (take(","));
    expect(close);
    return out;
  }

  /** {@code (a :> 1 @@ b :> 2)}, or a parenthesised value. */
  private Object function() {
    at++;
    var out = new LinkedHashMap<Object, Object>();
    do {
      var key = value();
      space();
      if (!take(":>")) {
        expect(")");
        return key;
      }
      out.put(key, value());
      space();
    } while (take("@@"));
    expect(")");
    return out;
  }

  /** {@code [a |-> 1, b |-> 2]}. */
  private Map<Object, Object> record() {
    at++;
    var out = new LinkedHashMap<Object, Object>();
    space();
    if (take("]")) {
      return out;
    }
    do {
      space();
      var field = word();
      space();
      expect("|->");
      out.put(field, value());
      space();
    } while (take(","));
    expect("]");
    return out;
  }

  private String string() {
    at++;
    var out = new StringBuilder();
    while (at < text.length() && text.charAt(at) != '"') {
      char next = text.charAt(at++);
      out.append(next == '\\' && at < text.length() ? text.charAt(at++) : next);
    }
    expect("\"");
    return out.toString();
  }

  /** A number, {@code TRUE}, {@code FALSE}, or a model value's name. */
  private Object word() {
    int start = at;
    while (at < text.length()
        && (Character.isLetterOrDigit(text.charAt(at)) || "_-".indexOf(text.charAt(at)) >= 0)) {
      at++;
    }
    var word = text.substring(start, at);
    if (word.isEmpty()) {
      throw wrong("a value");
    }
    if (word.matches("-?\\d+")) {
      return Long.parseLong(word);
    }
    return word.equals("TRUE") || word.equals("FALSE") ? (Object) word.equals("TRUE") : word;
  }

  private void space() {
    while (at < text.length() && Character.isWhitespace(text.charAt(at))) {
      at++;
    }
  }

  private boolean take(String token) {
    space();
    if (text.startsWith(token, at)) {
      at += token.length();
      return true;
    }
    return false;
  }

  private void expect(String token) {
    if (!take(token)) {
      throw wrong("'" + token + "'");
    }
  }

  private IllegalArgumentException wrong(String expected) {
    return new IllegalArgumentException(
        Plain.format("not a TLA+ value: expected %s at %d of %s", expected, at, text));
  }
}
