// The quickstart's step 4 asserted with AssertJ, the failure pinned: scripts/frameworks.sh puts
// it in place of src/test/java/SortTest.java and captures what the build prints.
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.integers;
import static io.proptastic.Proptastic.lists;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class SortTest {
  @Test
  void sortsThreeNumbers() {
    assertThat(Sort.sort(List.of(3, 1, 2))).containsExactly(1, 2, 3);
  }

  // snippet: quickstart-pinned-assertj
  @Test
  void sortKeepsSize() {
    var anyList = lists(integers());
    forAll(anyList)
        .example(List.of(0, 0)) // the input proptastic found
        .check(xs -> assertThat(Sort.sort(xs)).hasSize(xs.size()));
  }
  // end snippet
}
