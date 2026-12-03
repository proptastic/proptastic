package io.proptastic.targets;

import java.util.List;

/** Code the worker's kit searches: a reader that breaks on one header of six codes. */
public final class Codes {
  private Codes() {}

  public static void read(List<Integer> codes) {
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

  /** Never ends for a header that starts 7 7: what the watchdog stops. */
  public static void hangs(List<Integer> codes) {
    if (codes.size() >= 2 && codes.get(0).intValue() == 7 && codes.get(1).intValue() == 7) {
      while (codes.size() > 0) {
        Thread.onSpinWait();
      }
    }
  }
}
