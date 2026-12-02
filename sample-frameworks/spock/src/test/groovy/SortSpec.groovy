// snippet: spock-test
import static io.proptastic.Proptastic.forAll
import static io.proptastic.Proptastic.integers
import static io.proptastic.Proptastic.lists

import spock.lang.Specification

class SortSpec extends Specification {
  def "sort keeps the size"() {
    setup:
    forAll(lists(integers())).check { xs ->
      assert sort(xs).size() == xs.size()
    }
  }

  /** A sort with a bug: a set drops repeated values. */
  static List<Integer> sort(List<Integer> xs) {
    new ArrayList<>(new TreeSet<>(xs))
  }
}
// end snippet
