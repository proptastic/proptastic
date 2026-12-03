package drawing;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/concepts/targeted-tries.mdx: target, which climbs toward the baskets that cost the most. */
class TargetTest {
  static long total(List<Integer> basket) {
    return basket.stream().mapToLong(Integer::longValue).sum();
  }

  /** Free delivery is a promise for baskets under 15,000 cents, said to hold for every basket. */
  static boolean deliveredFree(List<Integer> basket) {
    return total(basket) < 15_000;
  }

  @Tag("failing")
  // snippet: target-totals
  @Test
  void deliveryIsFreeForEveryBasket() {
    forAll(lists(integers().atLeast(0).atMost(1_000)))
        .check(
            basket -> {
              target(total(basket));
              classify(total(basket) >= 10_000, "10,000 cents or more");
              assertTrue(deliveredFree(basket));
            });
  }
  // end snippet
}
