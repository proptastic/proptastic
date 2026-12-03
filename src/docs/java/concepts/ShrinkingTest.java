package concepts;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/concepts/shrinking.mdx: a failure as found, and shrunk. */
class ShrinkingTest {
  static int total(List<Integer> prices) {
    return prices.stream().mapToInt(Integer::intValue).sum();
  }

  @Tag("failing")
  // snippet: a-small-basket
  @Test
  void aSmallBasketCostsUnderAHundred() {
    forAll(lists(integers().atLeast(0).atMost(1_000)).ofSize(atMost(5)))
        .check(prices -> assertThat(total(prices)).isLessThan(100));
  }

  // end snippet

  /** The same property with shrinking off: the first failing input, as it was found. */
  // This calls the property, not a copy: the random stream is keyed on the test's name, and a
  // copy under another name would find another input.
  @SuppressWarnings("JUnitMethodInvoked")
  @Tag("failing")
  @Test
  void asFound() {
    System.setProperty("proptastic.shrink", "false");
    try {
      aSmallBasketCostsUnderAHundred();
    } finally {
      System.clearProperty("proptastic.shrink");
    }
  }

  @Tag("failing")
  // snippet: a-short-name
  @Test
  void aNameFitsTheField() {
    forAll(strings()).check(name -> assertThat(name).hasSizeLessThanOrEqualTo(5));
  }
  // end snippet
}
