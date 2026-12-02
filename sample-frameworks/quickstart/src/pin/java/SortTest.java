// The quickstart's step 4, the failure pinned: scripts/frameworks.sh puts it in place of
// src/test/java/SortTest.java and captures what the build prints.
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.integers;
import static io.proptastic.Proptastic.lists;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class SortTest {
  @Test
  void sortsThreeNumbers() {
    assertEquals(List.of(1, 2, 3), Sort.sort(List.of(3, 1, 2)));
  }

  // snippet: quickstart-pinned
  @Test
  void sortKeepsSize() {
    var anyList = lists(integers());
    forAll(anyList)
        .example(List.of(0, 0)) // the input proptastic found
        .check(xs -> assertEquals(xs.size(), Sort.sort(xs).size()));
  }
  // end snippet
}
