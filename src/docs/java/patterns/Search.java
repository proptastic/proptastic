package patterns;

import java.util.List;

/** Looking a value up in a sorted list. */
final class Search {
  private Search() {}

  // snippet: binary-search
  /**
   * Whether {@code sorted} holds {@code target}, halving the range it
   * looks in each time.
   */
  static boolean contains(List<Integer> sorted, int target) {
    int low = 0;
    int high = sorted.size() - 1;
    while (low < high) {
      int middle = (low + high) >>> 1;
      int value = sorted.get(middle);
      if (value == target) {
        return true;
      }
      if (value < target) {
        low = middle + 1;
      } else {
        high = middle - 1;
      }
    }
    return false;
  }

  // end snippet
}
