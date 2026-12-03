package io.proptastic;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * What differs between two states, down to the value that does: {@code reserved 15 → 30}, {@code
 * status[B] rejected → approved}. A function or record with the same keys, and a sequence of the
 * same length, are told apart key by key, the spec's {@code status[B]}; anything else as a whole.
 */
final class Differences {
  private Differences() {}

  /** Each of {@code to}'s variables that differs from {@code from}'s, in {@code to}'s order. */
  static List<String> between(Map<String, ?> from, Map<String, ?> to) {
    var out = new ArrayList<String>();
    to.forEach((variable, value) -> add(out, variable, from.get(variable), value));
    return out;
  }

  private static void add(
      List<String> out, String path, @Nullable Object from, @Nullable Object to) {
    if (Objects.equals(from, to)) {
      return;
    }
    if (from instanceof Map<?, ?> before
        && to instanceof Map<?, ?> after
        && before.keySet().equals(after.keySet())) {
      after.forEach((key, value) -> add(out, path + "[" + key + "]", before.get(key), value));
      return;
    }
    if (from instanceof List<?> before && to instanceof List<?> after) {
      if (before.size() == after.size()) {
        for (int index = 0; index < after.size(); index++) {
          add(out, path + "[" + (index + 1) + "]", before.get(index), after.get(index));
        }
        return;
      }
    }
    out.add(path + " " + Spec.plainly(from) + " → " + Spec.plainly(to));
  }
}
