package io.proptastic;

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
    var out = new LinkedHashMap<K, V>();
    for (int drawn = 0; out.size() < min; drawn++) {
      if (drawn > 10 * min + Source.FILTER_ATTEMPTS) {
        throw new Source.Rejected("maps(…)", "too few distinct keys for a map of " + min);
      }
      entry(d, out);
    }
    while (out.size() < max && d.flag(more())) {
      entry(d, out);
    }
    d.sized(depth, Sizes.Kind.MAP, out.size());
    return out;
  }

  private void entry(Source d, Map<K, V> out) {
    K key = d.draw(keys);
    V value = d.draw(values);
    out.putIfAbsent(key, value);
  }
}
