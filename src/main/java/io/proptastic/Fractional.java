package io.proptastic;

import org.jspecify.annotations.Nullable;

/**
 * Lengths or times from one point to another, each its whole seconds and nanoseconds, as {@code
 * java.time} keeps them: a whole second most tries, and one try in 8 a fraction of a second too.
 * The seconds shrink toward the second nearest zero, and the fraction goes first (decision 81).
 */
final class Fractional {
  /** How often a value has a fraction of a second: one try in 8. */
  static final double FRACTION = 1.0 / 8;

  static final long NANOS = 1_000_000_000L;

  private final long lowSecond;
  private final long lowNano;
  private final long highSecond;
  private final long highNano;
  private final Whole seconds;
  private final boolean even;

  /**
   * From {@code lowSecond} and {@code lowNano} to {@code highSecond} and {@code highNano}, each
   * nano in {@code [0, 1e9)}; the seconds drawn evenly if {@code even}, else leaning to the ends
   * and zero as integers do.
   */
  Fractional(long[] low, long[] high, boolean even) {
    this.lowSecond = low[0];
    this.lowNano = low[1];
    this.highSecond = high[0];
    this.highNano = high[1];
    this.seconds = new Whole(lowSecond, highSecond);
    this.even = even;
  }

  /** {@code {second, nano}}: a second within the range, then its fraction, if it has one. */
  long[] draw(Source source) {
    long second = even ? seconds.evenly(source) : seconds.draw(source);
    long least = second == lowSecond ? lowNano : 0;
    long most = second == highSecond ? highNano : NANOS - 1;
    if (least == most || !source.flag(FRACTION)) {
      return new long[] {second, least};
    }
    return new long[] {second, least + source.choice(most - least)};
  }

  /** The choices {@link #draw} draws {@code second} and {@code nano} from; null if it can't. */
  long @Nullable [] choicesOf(long second, long nano) {
    var index = seconds.indexOf(second);
    long least = second == lowSecond ? lowNano : 0;
    long most = second == highSecond ? highNano : NANOS - 1;
    if (index == null || nano < least || nano > most) {
      return null;
    }
    if (least == most) {
      return new long[] {index};
    }
    return nano == least ? new long[] {index, 0} : new long[] {index, 1, nano - least};
  }

  /** {@code nanos} as {@code {second, nano}}, the nano in {@code [0, 1e9)}. */
  static long[] split(long nanos) {
    return new long[] {Math.floorDiv(nanos, NANOS), Math.floorMod(nanos, NANOS)};
  }
}
