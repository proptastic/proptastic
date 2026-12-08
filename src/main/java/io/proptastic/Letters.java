package io.proptastic;

import java.util.Arrays;
import org.jspecify.annotations.Nullable;

/**
 * The characters a string domain draws from: an alphabet's, each as likely as another, the first
 * the simplest; or every code point in strings' order. Either can leave some out, by index, so a
 * left-out character is never drawn and nothing is filtered (decision 96).
 */
final class Letters {
  /** The alphabet's code points, or none for every code point. */
  private final int @Nullable [] alphabet;

  /** Every code point, less those left out, when there's no alphabet. */
  private final CodePoints all;

  private Letters(int @Nullable [] alphabet, CodePoints all) {
    this.alphabet = alphabet;
    this.all = all;
  }

  /**
   * {@code alphabet}'s characters, or every code point for none, the surrogates after them if
   * {@code surrogates}, without {@code leftOut}.
   */
  static Letters of(int @Nullable [] alphabet, int[] leftOut, boolean surrogates) {
    return new Letters(alphabet, surrogates ? CodePoints.WITH_SURROGATES : CodePoints.ALL)
        .without(leftOut);
  }

  /** These characters without {@code leftOut}. */
  Letters without(int[] leftOut) {
    if (leftOut.length == 0) {
      return this;
    }
    if (alphabet == null) {
      return new Letters(null, all.without(leftOut));
    }
    var out = Arrays.stream(alphabet).filter(point -> !contains(leftOut, point)).toArray();
    return new Letters(out, all);
  }

  /** Whether there's no character left to draw. */
  boolean none() {
    return alphabet != null && alphabet.length == 0;
  }

  /**
   * Every code point, less those left out, where these lean to the edge characters; null for an
   * alphabet, which doesn't.
   */
  @Nullable CodePoints leaning() {
    return alphabet == null ? all : null;
  }

  /** Whether {@code point} is one of these characters, one they draw. */
  boolean has(int point) {
    return alphabet == null ? all.index(point) >= 0 : contains(alphabet, point);
  }

  /** One character; at random, an edge character one time in four, without an alphabet. */
  int draw(Source source) {
    return alphabet == null ? all.draw(source) : alphabet[(int) source.even(alphabet.length - 1)];
  }

  /** One character, with no lean to the edges: a string writes its own where it leans. */
  int plain(Source source) {
    return alphabet == null ? all.plain(source) : draw(source);
  }

  private static boolean contains(int[] points, int point) {
    return Arrays.stream(points).anyMatch(each -> each == point);
  }
}
