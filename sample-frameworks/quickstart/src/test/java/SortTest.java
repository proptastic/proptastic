// snippet: quickstart-test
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

  @Test
  void sortKeepsSize() {
    var anyList = lists(integers());
    forAll(anyList).check(xs -> assertEquals(xs.size(), Sort.sort(xs).size()));
  }
}
// end snippet
