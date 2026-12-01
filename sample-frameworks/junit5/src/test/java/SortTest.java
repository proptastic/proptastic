// snippet: junit5-test
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.integers;
import static io.proptastic.Proptastic.lists;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

class SortTest {
  @Test
  void sortKeepsSize() {
    var anyList = lists(integers());
    forAll(anyList).check(xs -> assertEquals(xs.size(), sort(xs).size()));
  }

  /** A sort with a bug: a set drops repeated values. */
  static List<Integer> sort(List<Integer> xs) {
    return new ArrayList<>(new TreeSet<>(xs));
  }
}
// end snippet
