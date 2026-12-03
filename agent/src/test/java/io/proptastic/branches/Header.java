package io.proptastic.branches;

import java.util.List;

/**
 * Headers whose bugs only one value reaches: six small codes, 3 1 4 1 5 9, which a search climbs
 * code by code; and FUZZ, four bytes, which takes comparisons fed back to find (F6).
 */
public final class Header {
  private Header() {}

  public static void codes(List<Integer> codes) {
    if (codes.size() >= 6
        && codes.get(0).intValue() == 3
        && codes.get(1).intValue() == 1
        && codes.get(2).intValue() == 4
        && codes.get(3).intValue() == 1
        && codes.get(4).intValue() == 5
        && codes.get(5).intValue() == 9) {
      throw new IllegalStateException("a header of 3 1 4 1 5 9 breaks the reader");
    }
  }

  public static void read(List<Integer> bytes) {
    if (bytes.size() >= 4
        && bytes.get(0).intValue() == 'F'
        && bytes.get(1).intValue() == 'U'
        && bytes.get(2).intValue() == 'Z'
        && bytes.get(3).intValue() == 'Z') {
      throw new IllegalStateException("a header that says FUZZ breaks the reader");
    }
  }

  /** Breaks on one name: a string a search finds only by trying what the code compared with. */
  public static void named(String name) {
    if (name.equals("proptastic")) {
      throw new IllegalStateException("the name proptastic breaks the reader");
    }
  }
}
