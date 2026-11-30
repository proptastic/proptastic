// The quickstart's step 5, the sort fixed: scripts/frameworks.sh puts it in place of
// src/main/java/Sort.java, beside src/pin's test, and checks that the build then passes.
// snippet: quickstart-sort-fixed
import java.util.List;

class Sort {
  /** The numbers, smallest first. */
  static List<Integer> sort(List<Integer> numbers) {
    return numbers.stream().sorted().toList();
  }
}
// end snippet
