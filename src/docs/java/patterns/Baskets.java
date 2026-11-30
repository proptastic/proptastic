package patterns;

import java.util.HashMap;
import java.util.Map;

/** Fruit by name, with how many of each. */
final class Baskets {
  private Baskets() {}

  // snippet: combine
  /** Everything in both baskets. */
  static Map<String, Integer> combine(Map<String, Integer> left, Map<String, Integer> right) {
    var both = new HashMap<>(left);
    both.putAll(right);
    return both;
  }

  // end snippet
}
