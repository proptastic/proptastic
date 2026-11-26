package showcase;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/** The little functions the showcase's properties are about. */
final class Code {
  private Code() {}

  /** Sorted, by insertion. */
  static List<Integer> sort(List<Integer> xs) {
    var out = new ArrayList<Integer>(xs.size());
    for (Integer x : xs) {
      int at = out.size();
      while (at > 0 && out.get(at - 1) > x) {
        at--;
      }
      out.add(at, x);
    }
    return out;
  }

  /** Sorted, by way of a set: duplicates are lost, the bug a failing property finds. */
  static List<Integer> sortBySet(List<Integer> xs) {
    return List.copyOf(new TreeSet<>(xs));
  }

  /** Two sorted lists as one sorted list. */
  static List<Integer> merge(List<Integer> a, List<Integer> b) {
    var out = new ArrayList<Integer>(a.size() + b.size());
    int left = 0;
    int right = 0;
    while (left < a.size() || right < b.size()) {
      out.add(
          right == b.size() || (left < a.size() && a.get(left) <= b.get(right))
              ? a.get(left++)
              : b.get(right++));
    }
    return out;
  }

  static <T> Set<T> union(Set<T> a, Set<T> b) {
    var out = new LinkedHashSet<T>(a);
    out.addAll(b);
    return out;
  }

  /** Trimmed, lower case, each run of spaces one space. */
  static String normalize(String text) {
    return text.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
  }

  /** {@code x} in its place in sorted {@code xs}. The bug: it never goes at the front. */
  static List<Integer> insertSorted(List<Integer> xs, int x) {
    var out = new ArrayList<>(sort(xs));
    int at = 0;
    while (at < out.size() && out.get(at) < x) {
      at++;
    }
    if (at > 0) {
      out.add(at, x);
    }
    return out;
  }

  static int max(List<Integer> xs) {
    return xs.stream().mapToInt(Integer::intValue).max().orElseThrow();
  }
}
