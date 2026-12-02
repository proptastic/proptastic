package patterns;

import java.util.HashMap;
import java.util.Map;

/** Fruit by name, with how many of each. */
final class Baskets {
  private Baskets() {}

  // snippet: combine
  /** Everything in both baskets. */
  @SafeVarargs
  static Map<String, Integer> combine(Map<String, Integer>... baskets) {
    var all = new HashMap<String, Integer>();
    for (var basket : baskets) {
      all.putAll(basket);
    }
    return all;
  }

  // end snippet
}
