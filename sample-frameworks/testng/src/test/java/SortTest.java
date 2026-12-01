// snippet: testng-test
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.integers;
import static io.proptastic.Proptastic.lists;
import static org.testng.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import org.testng.annotations.Test;

public class SortTest {
  @Test
  public void sortKeepsSize() {
    var anyList = lists(integers());
    forAll(anyList).check(xs -> assertEquals(sort(xs).size(), xs.size()));
  }

  /** A sort with a bug: a set drops repeated values. */
  static List<Integer> sort(List<Integer> xs) {
    return new ArrayList<>(new TreeSet<>(xs));
  }
}
// end snippet
