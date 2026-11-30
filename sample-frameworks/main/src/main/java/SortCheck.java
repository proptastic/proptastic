// snippet: main-check
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.integers;
import static io.proptastic.Proptastic.lists;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

public class SortCheck {
  public static void main(String[] args) {
    forAll(lists(integers()))
        .check(
            xs -> {
              if (sort(xs).size() != xs.size()) {
                throw new AssertionError("sorted " + xs + " into " + sort(xs));
              }
            });
  }

  /** A sort with a bug: a set drops repeated values. */
  static List<Integer> sort(List<Integer> xs) {
    return new ArrayList<>(new TreeSet<>(xs));
  }
}
// end snippet
