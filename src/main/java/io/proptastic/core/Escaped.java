package io.proptastic.core;

import io.proptastic.Internal;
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
 * The characters proptastic escapes in a value, a pin line or an event, so a drawn string can't
 * hide or reorder what a person or an agent reads: controls, format characters (U+202E among them),
 * surrogates, private use, unassigned code points, and the line and paragraph separators, Unicode
 * 16.0.0's Cc, Cf, Cs, Co, Cn, Zl and Zp. The version is the contract's, not the JDK's, so a
 * counterexample prints the same on every JDK and in every edition (decision 101): the table,
 * {@code escaped.txt}, is written from Unicode 16.0's data by the build.
 */
@Internal
public final class Escaped {
  private Escaped() {}

  /** The Unicode version the table is, as the contract's {@code escaping.unicode} says. */
  public static final String UNICODE = "16.0.0";

  /** Each range's first code point, ascending, and its last, at the same place. */
  private static final int[][] RANGES = read();

  /** Whether {@code point} is escaped. */
  public static boolean escaped(int point) {
    int at = Arrays.binarySearch(RANGES[0], point);
    if (at >= 0) {
      return true;
    }
    int before = -at - 2;
    return before >= 0 && point <= RANGES[1][before];
  }

  private static int[][] read() {
    var firsts = new ArrayList<Integer>();
    var lasts = new ArrayList<Integer>();
    var table = Objects.requireNonNull(Escaped.class.getResourceAsStream("escaped.txt"));
    try (var reader = new BufferedReader(new InputStreamReader(table, StandardCharsets.US_ASCII))) {
      reader
          .lines()
          .filter(line -> !line.startsWith("#"))
          .forEach(
              line -> {
                int space = line.indexOf(' ');
                firsts.add(Integer.parseInt(line.substring(0, space), 16));
                lasts.add(Integer.parseInt(line.substring(space + 1), 16));
              });
    } catch (IOException e) {
      // the table is in the jar, beside this class
      throw new UncheckedIOException(e);
    }
    return new int[][] {ints(firsts), ints(lasts)};
  }

  private static int[] ints(List<Integer> values) {
    return values.stream().mapToInt(Integer::intValue).toArray();
  }
}
