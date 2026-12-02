// The quickstart's property asserted with AssertJ, for the page's AssertJ tabs:
// scripts/frameworks.sh puts it in place of src/test/java/SortTest.java and captures what the
// build prints.
// snippet: quickstart-test-assertj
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

  @Test
  void sortKeepsSize() {
    var anyList = lists(integers());
    forAll(anyList).check(xs -> assertThat(Sort.sort(xs)).hasSize(xs.size()));
  }
}
// end snippet
