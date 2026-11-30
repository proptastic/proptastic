package sorting;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

/** docs/README.md's property. */
class SortTest {
  static List<Integer> sort(List<Integer> xs) {
    return xs.stream().sorted().toList();
  }

  // snippet: sort-keeps-size
  @Test
  void sortKeepsSize() {
    forAll(lists(integers()))
        .example(List.of(0, 0))
        .check(xs -> assertEquals(xs.size(), sort(xs).size()));
  }
  // end snippet
}
