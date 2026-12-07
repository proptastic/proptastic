package io.proptastic.core;

import io.proptastic.Internal;

/**
 * What shrinking knows of a string's characters: the bound a character's choice is drawn under, so
 * it can tell one from any other choice, and how many everyday characters come first in their order
 * (the 95 of printable ASCII, from {@code a}). A failure with fewer characters past them is
 * simpler, however many choices it takes: {@code "aaaaaa"} rather than {@code "aa𐀀𐀀"}, which
 * Java's {@code length()} counts as six too (decision 43).
 */
@Internal
public final class Characters {
  private Characters() {}

  /** Printable ASCII, first in the order: letters, digits, then the rest. */
  public static final int EVERYDAY = 95;

  /** The control characters, after printable ASCII. */
  public static final int CONTROLS = 33;

  private static final int SURROGATES = 0x800;

  /** Every code point but the surrogates. */
  public static final int COUNT =
      EVERYDAY + CONTROLS + (Character.MAX_CODE_POINT + 1 - 128 - SURROGATES);

  /** The bound a character's choice is drawn under: its place in the order, at most this. */
  public static final long BOUND = COUNT - 1L;

  /**
   * The bound a character's choice is drawn under with {@code .loneSurrogates()}: the surrogates
   * after every code point (decision 163).
   */
  public static final long BOUND_WITH_SURROGATES = BOUND + SURROGATES;

  /** Whether the choice at {@code at} is a character past the everyday ones. */
  static boolean unusual(long[] values, long[] bounds, int at) {
    return (bounds[at] == BOUND || bounds[at] == BOUND_WITH_SURROGATES)
        && Long.compareUnsigned(values[at], EVERYDAY) >= 0;
  }

  /** How many of {@code values} are characters past the everyday ones. */
  static int unusual(long[] values, long[] bounds) {
    int count = 0;
    for (int at = 0; at < values.length; at++) {
      if (unusual(values, bounds, at)) {
        count++;
      }
    }
    return count;
  }
}
