package output;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertFalse;

import io.proptastic.Domain;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/reference/failure-output.mdx: a value too wide for its line, and one that's escaped. */
@Tag("failing")
class LayoutTest {
  static int total(List<Integer> prices) {
    return prices.stream().mapToInt(Integer::intValue).sum();
  }

  // snippet: a-long-order
  static Domain<Integer> bigPrices() {
    return integers().atLeast(50_000).atMost(999_999);
  }

  @Test
  void aLongOrderStaysUnderAMillion() {
    forAll(lists(bigPrices()).ofSize(atLeast(10)))
        .check(prices -> assertThat(total(prices)).isLessThan(1_000_000));
  }

  // end snippet

  /** U+202E, which turns the text after it right to left: written by its code point. */
  static final String RIGHT_TO_LEFT = Character.toString(0x202E);

  // snippet: a-name-shown-safely
  @Test
  void aNameHasNoControlCharacters() {
    forAll(strings().from("ab" + RIGHT_TO_LEFT))
        .check(name -> assertFalse(name.contains(RIGHT_TO_LEFT)));
  }

  // end snippet

  // snippet: a-test-shown-by-name
  @Nested
  class WhenSorting {
    @Test
    @DisplayName("sorting keeps every element")
    void keepsSizeNamed() {
      var numbers = lists(integers());
      forAll(numbers).check(xs -> assertThat(Set.copyOf(xs)).hasSameSizeAs(xs));
    }
  }
  // end snippet
}
