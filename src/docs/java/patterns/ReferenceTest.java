package patterns;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.proptastic.Domain;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/patterns/compare-with-a-reference.mdx. */
class ReferenceTest {
  @Tag("failing")
  // snippet: reference
  @Test
  void binarySearchAgreesWithAScan() {
    forAll(sortedLists(), digits())
        .check(
            (sorted, target) -> {
              boolean expected = sorted.contains(target);

              assertEquals(expected, Search.contains(sorted, target));
            });
  }

  static Domain<List<Integer>> sortedLists() {
    return lists(digits()).map(values -> values.stream().sorted().toList());
  }

  static Domain<Integer> digits() {
    return integers().atLeast(0).atMost(9);
  }

  // end snippet
}
