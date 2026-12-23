package io.proptastic.core;

import java.util.Locale;
import java.util.Optional;

/// A drawn `int` or `long` as a failure shows it (decision 188): at or near its type's bound by the
/// bound's name, `Integer.MAX_VALUE`, `Long.MIN_VALUE + 2`; within one of a power of two from 2^17
/// in hex, `0x7FFF_FFFF`, `0x1_0000_0000L`; any other in decimal. A number of five digits or fewer
/// is always decimal, as it's below the least such power and far from an `int`'s bound, so a
/// `byte`'s, a `short`'s and a `char`'s never change. Each form is source Java reads as the same
/// number, so the pin line still compiles to the value that failed. `PROPTASTIC_NUMBERS=decimal`
/// writes every one in decimal.
final class WholeNumbers {
  private WholeNumbers() {}

  /// How far from its bound a number is still named by it: two digits. The nearest multiple of
  /// 1,000 to any bound is 295 from it (`4,294,967,000`), so a number a person rounded, such as a
  /// threshold, prints as they wrote it.
  private static final long NEAR = 99;

  /// The least power of two a number within one of is written in hex: the first past five digits.
  private static final long LEAST_POWER = 1L << 17;

  /// The two types whose numbers this names, each with its class, bounds and literal's suffix.
  enum Width {
    INT("Integer", Integer.MIN_VALUE, Integer.MAX_VALUE, ""),
    LONG("Long", Long.MIN_VALUE, Long.MAX_VALUE, "L");

    private final String type;
    private final long min;
    private final long max;
    private final String suffix;

    Width(String type, long min, long max, String suffix) {
      this.type = type;
      this.min = min;
      this.max = max;
      this.suffix = suffix;
    }
  }

  /// `number` as people read it: `Integer.MAX_VALUE`, `0xFFFF_FFFF`, `50`, with no suffix.
  static String shown(long number, Width width) {
    return bound(number, width).or(() -> hex(number)).orElseGet(() -> Long.toString(number));
  }

  /// `number` as Java source: `Integer.MAX_VALUE`, `0xFFFF_FFFFL`, `50L`.
  static String source(long number, Width width) {
    return bound(number, width)
        .orElseGet(() -> hex(number).orElseGet(() -> Long.toString(number)) + width.suffix);
  }

  /// `Integer.MAX_VALUE`, `Long.MAX_VALUE - 1` or `Integer.MIN_VALUE + 2`, for a number within
  /// [#NEAR] of its type's bound; none for any other.
  private static Optional<String> bound(long number, Width width) {
    if (!Settings.namesNumbers()) {
      return Optional.empty();
    }
    // a difference past a long overflows to a negative one, so is never within NEAR
    long belowMax = width.max - number;
    long aboveMin = number - width.min;
    if (belowMax >= 0 && belowMax <= NEAR) {
      return Optional.of(width.type + ".MAX_VALUE" + (belowMax == 0 ? "" : " - " + belowMax));
    }
    if (aboveMin >= 0 && aboveMin <= NEAR) {
      return Optional.of(width.type + ".MIN_VALUE" + (aboveMin == 0 ? "" : " + " + aboveMin));
    }
    return Optional.empty();
  }

  /// `0x7FFF_FFFF`, `0x1_0000_0000` or `-0x8000_0001`, for a number within one of a power of two
  /// from [#LEAST_POWER]: all ones, the high bit, or one past it; none for any other.
  private static Optional<String> hex(long number) {
    // Long.MIN_VALUE's magnitude overflows to itself, below the least: it's named as a bound
    long magnitude = Math.abs(number);
    if (magnitude < LEAST_POWER - 1 || !nearPower(magnitude) || !Settings.namesNumbers()) {
      return Optional.empty();
    }
    var sign = magnitude == number ? "" : "-";
    return Optional.of(sign + "0x" + grouped(Long.toHexString(magnitude)));
  }

  /// Whether `magnitude` is a power of two, or one either side of one.
  private static boolean nearPower(long magnitude) {
    return Long.bitCount(magnitude) == 1
        || Long.bitCount(magnitude + 1) == 1
        || Long.bitCount(magnitude - 1) == 1;
  }

  /// `digits` in capitals, an underscore between each four from the right: `1_0000_0000`.
  private static String grouped(String digits) {
    var out = new StringBuilder(digits.toUpperCase(Locale.ROOT));
    for (int at = out.length() - 4; at > 0; at -= 4) {
      out.insert(at, '_');
    }
    return out.toString();
  }
}
