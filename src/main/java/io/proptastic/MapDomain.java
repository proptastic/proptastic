package io.proptastic;

import io.proptastic.core.Spans;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Maps from a key domain to a value domain, in the order drawn. Each entry draws its key, then its
 * value; a drawn duplicate key is dropped.
 */
public final class MapDomain<K, V> extends SizedDomain<Map<K, V>, MapDomain<K, V>> {
  private final Domain<K> keys;
  private final Domain<V> values;

  MapDomain(Domain<K> keys, Domain<V> values, int min, int max, double average) {
    super(min, max, average);
    this.keys = keys;
    this.values = values;
  }

  @Override
  MapDomain<K, V> sized(int min, int max, double average) {
    return new MapDomain<>(keys, values, min, max, average);
  }

  @Override
  String shape() {
    return "maps("
        + keys.shape()
        + ","
        + values.shape()
        + ")["
        + min
        + ","
        + max
        + "]"
        + averaged(average);
  }

  @Override
  Map<K, V> drawFrom(Source d) {
    int depth = d.sizing();
    int map = d.open(Spans.Label.MAP);
    var out = new LinkedHashMap<K, V>();
    for (int drawn = 0; out.size() < min; drawn++) {
      if (drawn > 10 * min + Source.FILTER_ATTEMPTS) {
        throw new Source.Rejected("maps(…)", "too few distinct keys for a map of " + min);
      }
      entry(d, d.mark(), out);
    }
    while (out.size() < max) {
      int flag = d.mark();
      if (!d.flag(more())) {
        break;
      }
      entry(d, flag, out);
    }
    d.close(map);
    d.sized(depth, Sizes.Kind.MAP, out.size());
    return out;
  }

  /** An entry, its span from {@code mark}: its flag, if it has one, then its key and value. */
  private void entry(Source d, int mark, Map<K, V> out) {
    int entry = d.open(Spans.Label.ENTRY, mark);
    K key = d.draw(keys);
    V value = d.draw(values);
    d.close(entry);
    out.putIfAbsent(key, value);
  }
}
