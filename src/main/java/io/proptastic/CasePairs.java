package io.proptastic;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * The letters a law's near draw swaps the case of, each beside its other case: Unicode 16.0.0's
 * upper and lower case letters whose simple case mapping is one letter of the other case, mapping
 * back (decision 171). The version is the contract's, {@code strings.casePairs}, not the JDK's, so
 * a seed draws the same on every JDK and in every edition: the table, {@code case-pairs.txt}, is
 * written from Unicode 16.0's data by the build.
 */
final class CasePairs {
  private CasePairs() {}

  /** The Unicode version the table is, as the contract's {@code strings.casePairs} says. */
  static final String UNICODE = "16.0.0";

  /** The letters, ascending, and each one's other case at the same place. */
  private static final int[][] PAIRS = read();

  /** {@code point}'s other case, or {@code point} itself if it's not a letter whose case swaps. */
  static int other(int point) {
    int at = Arrays.binarySearch(PAIRS[0], point);
    return at < 0 ? point : PAIRS[1][at];
  }

  /** How many letters swap. */
  static int count() {
    return PAIRS[0].length;
  }

  private static int[][] read() {
    var letters = new ArrayList<Integer>();
    var others = new ArrayList<Integer>();
    var table = Objects.requireNonNull(CasePairs.class.getResourceAsStream("case-pairs.txt"));
    try (var reader = new BufferedReader(new InputStreamReader(table, StandardCharsets.US_ASCII))) {
      reader
          .lines()
          .filter(line -> !line.startsWith("#"))
          .forEach(
              line -> {
                int space = line.indexOf(' ');
                letters.add(Integer.parseInt(line.substring(0, space), 16));
                others.add(Integer.parseInt(line.substring(space + 1), 16));
              });
    } catch (IOException e) {
      // the table is in the jar, beside this class
      throw new UncheckedIOException(e);
    }
    return new int[][] {ints(letters), ints(others)};
  }

  private static int[] ints(List<Integer> values) {
    return values.stream().mapToInt(Integer::intValue).toArray();
  }
}
