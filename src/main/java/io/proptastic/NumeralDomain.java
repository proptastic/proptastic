package io.proptastic;

import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Text that looks like a number, for code that parses one: {@code numerals()}. Plainly a whole
 * number drawn as {@code longs()} draws it, in decimal with {@code -} before a negative, then, one
 * try in 4, a point and one to three digits; a failure shrinks toward {@code 0}. One try in 8 it's
 * an edge instead, where parsers disagree: a sign or a point alone, a point with no digit on one
 * side, a negative zero, a leading zero, an exponent, hex in either case and past {@code
 * Integer.MAX_VALUE}, Java's long suffix, the words float parsers take, padding, digit separators,
 * and digits from other scripts (decision 154).
 */
final class NumeralDomain extends Domain<String> {
  /** The edges, in this order. */
  static final List<String> EDGES =
      List.of(
          "-",
          "+",
          ".",
          "1.",
          ".5",
          "-0",
          "00",
          "1e5",
          "0x1F",
          "0X80000000",
          "1L",
          "NaN",
          "Infinity",
          " 1 ",
          "1_000",
          "١٢٣",
          "１",
          "²");

  /** How often a numeral is an edge. */
  private static final double EDGE = 1.0 / 8;

  /** How often a plain numeral has a fraction. */
  private static final double FRACTION = 1.0 / 4;

  /** The most digits a fraction has. */
  private static final int DIGITS = 3;

  /** A numeral the plain path writes: a whole number, then any fraction. */
  private static final Pattern PLAIN =
      Pattern.compile("(?<whole>-?[0-9]+)(?:\\.(?<fraction>[0-9]{1,3}))?");

  private static final LongDomain WHOLE = Proptastic.longs();

  @Override
  String drawFrom(Source source) {
    int mark = source.mark();
    if (source.edge(EDGE)) {
      return edge(source, mark, EDGES.get((int) source.even(EDGES.size() - 1L)));
    }
    var text = new StringBuilder(Long.toString(WHOLE.drawFrom(source)));
    if (source.flag(FRACTION)) {
      int digits = 1 + (int) source.choice(DIGITS - 1L);
      text.append('.');
      for (int digit = 0; digit < digits; digit++) {
        text.append((char) ('0' + source.choice(9)));
      }
    }
    return text.toString();
  }

  /** No edge, the whole number, then whether there's a fraction, its length and its digits. */
  @Override
  long @Nullable [] plainChoices(String text) {
    var matcher = PLAIN.matcher(text);
    if (!matcher.matches()) {
      return null;
    }
    long whole;
    try {
      whole = Long.parseLong(matcher.group("whole"));
    } catch (NumberFormatException tooLong) {
      return null;
    }
    if (!Long.toString(whole).equals(matcher.group("whole"))) {
      return null;
    }
    // every long is a value longs() draws plainly
    var index = Objects.requireNonNull(WHOLE.plainChoices(whole));
    var fraction = matcher.group("fraction");
    if (fraction == null) {
      return then(new long[] {0}, index[0], 0);
    }
    var out = then(new long[] {0}, index[0], 1, fraction.length() - 1L);
    for (int at = 0; at < fraction.length(); at++) {
      out = then(out, fraction.charAt(at) - '0');
    }
    return out;
  }

  @Override
  String shape() {
    return "numerals";
  }
}
