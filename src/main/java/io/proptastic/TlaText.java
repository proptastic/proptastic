package io.proptastic;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * A state's value written back as TLA+, for TLC to read: what {@link Spec} compares, a number as
 * digits, a string quoted, a set {@code {…}}, a list {@code <<…>>} and a map as a function {@code
 * (A :> "new" @@ B :> "new")}. Comparing turned a model value and a number used as a key into
 * strings, so a string the config declares as a model value is written bare, and a key of digits as
 * a number.
 *
 * @param modelValues the model values the spec's config declares, {@code A} of {@code Orders = {A,
 *     B}}
 */
record TlaText(Set<String> modelValues) {
  private static final Pattern WHOLE = Pattern.compile("-?\\d+");

  /** {@code value} in TLA+; throws {@link IllegalArgumentException} for one TLA+ has no form of. */
  String of(@Nullable Object value) {
    if (value instanceof Boolean truth) {
      return truth ? "TRUE" : "FALSE";
    }
    if (value instanceof Long || value instanceof Integer) {
      return value.toString();
    }
    if (value instanceof String text) {
      return modelValues.contains(text) ? text : quoted(text);
    }
    if (value instanceof Set<?> members) {
      return joined(members, "{", "}");
    }
    if (value instanceof List<?> items) {
      return joined(items, "<<", ">>");
    }
    if (value instanceof Map<?, ?> function) {
      return function(function);
    }
    throw new IllegalArgumentException("TLA+ has no value " + value);
  }

  private String joined(Collection<?> items, String open, String close) {
    return items.stream().map(this::of).collect(Collectors.joining(", ", open, close));
  }

  /**
   * {@code (A :> 1 @@ B :> 2)}, from TLC's module; one with no keys, the function on {@code {}}.
   */
  private String function(Map<?, ?> function) {
    if (function.isEmpty()) {
      return "[key \\in {} |-> 0]";
    }
    return function.entrySet().stream()
        .map(entry -> key(String.valueOf(entry.getKey())) + " :> " + of(entry.getValue()))
        .collect(Collectors.joining(" @@ ", "(", ")"));
  }

  private String key(String key) {
    return WHOLE.matcher(key).matches() ? key : of(key);
  }

  private static String quoted(String text) {
    return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
  }
}
