package concepts;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/concepts/reading-a-failure.mdx: a pinned example that fails, and a value with no source. */
class PinsTest {
  /** Sorts by putting the list in a set, which drops a repeated value. */
  static List<Integer> sortBySet(List<Integer> xs) {
    return new ArrayList<>(new TreeSet<>(xs));
  }

  @Tag("failing")
  // snippet: a-pin-that-fails
  @Test
  void sortBySetKeepsSize() {
    forAll(lists(integers()))
        .example(List.of(0, 0))
        .check(xs -> assertThat(sortBySet(xs)).hasSameSizeAs(xs));
  }

  // end snippet

  // snippet: a-basket-class
  /** A class, not a record: proptastic can't write one as Java source. */
  static final class Basket {
    private final List<Integer> prices;

    Basket(List<Integer> prices) {
      this.prices = List.copyOf(prices);
    }

    int total() {
      return prices.stream().mapToInt(Integer::intValue).sum();
    }

    @Override
    public String toString() {
      return "Basket" + prices;
    }
  }

  // end snippet

  @Tag("failing")
  // snippet: a-basket-with-no-source
  @Test
  void aBasketCostsUnderAThousand() {
    forAll(lists(integers().atLeast(0).atMost(500)).map(Basket::new))
        .check(basket -> assertThat(basket.total()).isLessThan(1_000));
  }
  // end snippet
}
