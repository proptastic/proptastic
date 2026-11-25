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

  MapDomain(Domain<K> keys, Domain<V> values, int min, int max) {
    super(min, max);
    this.keys = keys;
    this.values = values;
  }

  @Override
  MapDomain<K, V> sized(int min, int max) {
    return new MapDomain<>(keys, values, min, max);
  }

  @Override
  String shape() {
    return "maps(" + keys.shape() + "," + values.shape() + ")[" + min + "," + max + "]";
  }

  @Override
  Map<K, V> drawFrom(Source d) {
    var out = new LinkedHashMap<K, V>();
    for (int drawn = 0; out.size() < min; drawn++) {
      if (drawn > 10 * min + Source.FILTER_ATTEMPTS) {
        throw new Source.Rejected("maps(…)", "too few distinct keys for a map of " + min);
      }
      entry(d, out);
    }
    while (out.size() < max && d.choices().flag(MORE)) {
      entry(d, out);
    }
    return out;
  }

  private void entry(Source d, Map<K, V> out) {
    K key = d.draw(keys);
    V value = d.draw(values);
    out.putIfAbsent(key, value);
  }
}
