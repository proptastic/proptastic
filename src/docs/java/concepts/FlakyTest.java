package concepts;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/concepts/shrinking.mdx: a failure that doesn't come back when its input runs again. */
class FlakyTest {
  /** A cache with a bug: a miss answers 0, and only then loads the price. */
  static final class PriceCache {
    private final Map<Integer, Integer> prices = new HashMap<>();

    int price(int sku) {
      var known = prices.get(sku);
      prices.put(sku, listPrice(sku));
      return known == null ? 0 : known;
    }
  }

  static int listPrice(int sku) {
    return 100 + sku % 50;
  }

  // snippet: a-cache-kept-between-tries
  private final PriceCache cache = new PriceCache();

  // end snippet

  @Tag("failing")
  // snippet: a-cache-property
  @Test
  void theCacheAnswersTheListPrice() {
    forAll(integers().atLeast(1).atMost(1_000))
        .check(sku -> assertEquals(listPrice(sku), cache.price(sku)));
  }
  // end snippet
}
