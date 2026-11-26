package com.example;

import java.util.ArrayList;
import java.util.List;

/** Lists of whole numbers. */
public final class Lists {
  private Lists() {}

  /** The list in reverse order, by swapping from both ends. */
  public static List<Integer> reversed(List<Integer> xs) {
    var out = new ArrayList<Integer>(xs);
    for (int i = 0, j = out.size() - 1; i < j; i++, j--) {
      Integer tmp = out.get(i);
      out.set(i, out.get(j));
      out.set(j, tmp);
    }
    return out;
  }

  /** The list sorted, by insertion. */
  public static List<Integer> sorted(List<Integer> xs) {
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
}
