package io.proptastic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import org.jspecify.annotations.Nullable;

/**
 * The sizes a run's sized domains drew, for its statistics (decision 100): a list's, set's or map's
 * elements, a byte string's bytes, a string's code points. A draw that is itself sized is named by
 * its draw, {@code xs}; sized values inside one by their kind and the draw, {@code strings in xs},
 * however deep. Each is said as the 50th, 90th and 99th percentiles of every value drawn, by
 * nearest rank, in the order of the draws, each draw's own row first, so two runs compare line for
 * line.
 */
final class Sizes {
  /** The kinds of sized value, as a row names those inside a draw. */
  enum Kind {
    LIST("lists"),
    SET("sets"),
    MAP("maps"),
    BYTES("byte strings"),
    STRING("strings");

    final String plural;

    Kind(String plural) {
      this.plural = plural;
    }
  }

  /** One value's size: in which draw, whether it was the draw itself, its kind. */
  record Drawn(int draw, boolean itself, Kind kind, int size) {}

  /** Where a row's sizes come from: a draw itself, or a kind of value inside it. */
  private record Key(int draw, @Nullable Kind inside) {}

  /** The percentiles a row says. */
  record Percentiles(int p50, int p90, int p99) {}

  /** Each row's sizes: how many values of each size, a size its index. */
  private final Map<Key, long[]> counts = new LinkedHashMap<>();

  /** Adds one try's sizes, once it ran. */
  void add(List<Drawn> sizes) {
    for (var drawn : sizes) {
      var key = new Key(drawn.draw(), drawn.itself() ? null : drawn.kind());
      var row = counts.computeIfAbsent(key, unused -> new long[16]);
      if (drawn.size() >= row.length) {
        row = Arrays.copyOf(row, Math.max(row.length * 2, drawn.size() + 1));
        counts.put(key, row);
      }
      row[drawn.size()]++;
    }
  }

  /** Whether no sized value was drawn. */
  boolean isEmpty() {
    return counts.isEmpty();
  }

  /** Each row by its label, {@code name} naming each draw by its place. */
  Map<String, Percentiles> rows(IntFunction<String> name) {
    var rows = new LinkedHashMap<String, Percentiles>();
    var inOrder = new ArrayList<>(counts.entrySet());
    // by draw, each draw's own row first, then the kinds inside it as they first came
    inOrder.sort(
        Comparator.comparingInt((Map.Entry<Key, long[]> entry) -> entry.getKey().draw())
            .thenComparing(entry -> entry.getKey().inside() != null));
    inOrder.forEach(
        entry -> {
          var key = entry.getKey();
          var row = entry.getValue();
          var draw = name.apply(key.draw());
          var inside = key.inside();
          var label = inside == null ? draw : inside.plural + " in " + draw;
          rows.put(label, new Percentiles(at(row, 50), at(row, 90), at(row, 99)));
        });
    return rows;
  }

  /**
   * The {@code percent}th percentile, by nearest rank: the least size with that share at or below.
   */
  static int at(long[] row, int percent) {
    long all = Arrays.stream(row).sum();
    long rank = Math.max(1, (all * percent + 99) / 100);
    long seen = 0;
    for (int size = 0; size < row.length; size++) {
      seen += row[size];
      if (seen >= rank) {
        return size;
      }
    }
    return row.length - 1;
  }

  /** A try's sizes as they're drawn, for {@link Source} to add to. */
  static List<Drawn> forATry() {
    return new ArrayList<>();
  }
}
