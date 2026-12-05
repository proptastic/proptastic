package io.proptastic.races;

import java.util.Arrays;

/**
 * 8. A lost update on an array element: the counts' array is final, so no field is written, only an
 * element of it, read and written by {@code counts[0]++}.
 */
public final class Tallies {
  private final int[] counts = new int[2];

  public void increment() {
    counts[0]++;
  }

  @Override
  public String toString() {
    return "counts " + Arrays.toString(counts);
  }
}
