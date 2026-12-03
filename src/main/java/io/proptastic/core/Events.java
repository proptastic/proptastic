package io.proptastic.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * The side channel, until there's a {@code TestReporter} hook: each property's last event as one
 * JSON line, in mutastic's envelope, under {@code build/proptastic/events/<Class#method>.json}. One
 * file per test, not a shared log, so tests running at once never interleave. {@code
 * PROPTASTIC_EVENTS=false} writes none.
 */
public final class Events {
  private Events() {}

  public static final String SCHEMA = "proptastic.events/v1";
  public static final String SETTING = Setting.EVENTS.property();

  /** Whether events and the manifest are written: unless {@code PROPTASTIC_EVENTS} is false. */
  public static boolean on() {
    return on(System.getenv());
  }

  /** {@link #on()}, with {@code environment} in place of the process's. */
  static boolean on(Map<String, String> environment) {
    return !"false".equals(Setting.EVENTS.value(environment));
  }

  /** An event's fields in order; values are strings, numbers, booleans, lists, maps or null. */
  public static Map<String, Object> event(String reason, String property) {
    var event = new LinkedHashMap<String, Object>();
    event.put("schema", SCHEMA);
    event.put("edition", "java");
    event.put("reason", reason);
    event.put("property", property);
    return event;
  }

  /** Writes {@code event} for {@code id}; a write that fails never fails the test. */
  public static void write(Path dir, String id, Map<String, Object> event) {
    if (!on()) {
      return;
    }
    try {
      var file = dir.resolve("events").resolve(id.replaceAll("[^A-Za-z0-9._#-]", "_") + ".json");
      Files.createDirectories(file.getParent());
      Files.writeString(file, json(event) + "\n", StandardCharsets.UTF_8);
    } catch (IOException | RuntimeException e) {
      // the message already carries everything; the side channel is a convenience
    }
  }

  public static String json(@Nullable Object value) {
    if (value == null) {
      return "null";
    }
    if (value instanceof String text) {
      return string(text);
    }
    if (value instanceof Number || value instanceof Boolean) {
      return value.toString();
    }
    if (value instanceof Collection<?> items) {
      return array(items);
    }
    if (value instanceof Map<?, ?> map) {
      return object(map);
    }
    return json(value.toString());
  }

  private static String string(String text) {
    var out = new StringBuilder("\"");
    text.codePoints().forEach(point -> append(out, point));
    return out.append('"').toString();
  }

  private static void append(StringBuilder out, int point) {
    switch (point) {
      case '"' -> out.append("\\\"");
      case '\\' -> out.append("\\\\");
      case '\n' -> out.append("\\n");
      case '\r' -> out.append("\\r");
      case '\t' -> out.append("\\t");
      default -> {
        if (escaped(point)) {
          for (char unit : Character.toChars(point)) {
            out.append(String.format("\\u%04x", (int) unit));
          }
        } else {
          out.appendCodePoint(point);
        }
      }
    }
  }

  /** Controls, and the invisible ones a reader of the file couldn't see: format and separators. */
  private static boolean escaped(int point) {
    return point < 0x20
        || point == 0x7f
        || Character.getType(point) == Character.FORMAT
        || point == 0x2028
        || point == 0x2029;
  }

  private static String array(Collection<?> items) {
    var out = new StringBuilder("[");
    boolean first = true;
    for (var item : items) {
      out.append(first ? "" : ",").append(json(item));
      first = false;
    }
    return out.append(']').toString();
  }

  private static String object(Map<?, ?> map) {
    var out = new StringBuilder("{");
    boolean first = true;
    for (var entry : map.entrySet()) {
      out.append(first ? "" : ",")
          .append(json(String.valueOf(entry.getKey())))
          .append(':')
          .append(json(entry.getValue()));
      first = false;
    }
    return out.append('}').toString();
  }
}
