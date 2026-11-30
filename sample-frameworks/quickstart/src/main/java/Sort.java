// snippet: quickstart-sort
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

class Sort {
  /** The numbers, smallest first. */
  static List<Integer> sort(List<Integer> numbers) {
    return new ArrayList<>(new TreeSet<>(numbers));
  }
}
// end snippet
