package io.proptastic;

import io.proptastic.core.Characters;
import org.jspecify.annotations.Nullable;

/**
 * Strings of Unicode code points, lengths counted in code points. The simplest character is {@code
 * a}; after the letters come digits, the rest of printable ASCII, controls, then the rest of
 * Unicode, so a counterexample shrinks to the plainest characters that still fail.
 *
 * <p>At random, about one character in four is an edge character, where text handling breaks: the
 * characters escapes and separators use, whitespace beyond the space, the ends of ASCII and
 * Latin-1, characters past the Basic Multilingual Plane (a surrogate pair in a Java string),
 * combining marks and joiners, and the bidi controls. Only the random draw leans to them: a
 * character is still one choice, its place in the order above, so shrinking lowers an edge
 * character toward plain ASCII as far as the failure allows, and a saved counterexample or corpus
 * entry decodes as it always did.
 */
public final class StringDomain extends Domain<String> {
  /** The longest a string is unless its length is said. */
  static final int MAX = 100;

  private static final String ASCII =
      "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
          + " !\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~";

  /** Control characters, after the printable ones. */
  private static final int CONTROLS = Characters.CONTROLS;

  private static final int SURROGATES = 0x800;

  /** Every code point but the surrogates, in order: shrinking knows a character by this bound. */
  static final int CODE_POINTS = Characters.COUNT;

  /** A character's chance of being an edge character, at random. */
  static final double EDGE = 0.25;

  /** The edge characters, the likeliest to break text handling first. */
  static final int[] EDGES = {
    // where escapes and separators live
    '\\',
    '|',
    '"',
    '\'',
    '/',
    ',',
    ';',
    '%',
    '&',
    '<',
    '>',
    // whitespace other than the space, which ASCII already has
    '\t',
    '\n',
    '\r',
    0x0B,
    0x0C,
    0x85,
    0xA0,
    0x1680,
    0x2000,
    0x200B,
    0x2028,
    0x2029,
    0x3000,
    0xFEFF,
    // the ends of ASCII and Latin-1
    0x00,
    0x1F,
    0x7F,
    0x80,
    0x9F,
    0xFF,
    // past the Basic Multilingual Plane, and the last characters inside it
    0x10000,
    0x1F600,
    0x1F468,
    0x10FFFF,
    0xFFFD,
    0xFFFF,
    // combining marks and joiners, which attach to the character before them
    0x0301,
    0x0308,
    0x0327,
    0x20DD,
    0x200C,
    0x200D,
    0xFE0F,
    // bidi controls and right-to-left letters
    0x202E,
    0x202D,
    0x200F,
    0x2066,
    0x05D0,
    0x0627,
  };

  /** Each edge character's choice, its place in the order. */
  private static final long[] EDGE_CHOICES =
      java.util.Arrays.stream(EDGES).mapToLong(StringDomain::choiceOf).toArray();

  private final int min;
  private final int max;

  /** The code points a string is drawn from, in order, the first the simplest; none for all. */
  private final int @Nullable [] alphabet;

  /** The average length asked for, or NaN for the minimum and about 7 more. */
  private final double average;

  StringDomain(int min, int max) {
    this(min, max, null, Double.NaN);
  }

  private StringDomain(int min, int max, int @Nullable [] alphabet, double average) {
    this.min = min;
    this.max = max;
    this.alphabet = alphabet;
    this.average = average;
  }

  /** Exactly {@code n} code points. */
  public StringDomain ofLength(int n) {
    return new StringDomain(n, n, alphabet, average);
  }

  /** One or two bounds: {@code ofLength(atLeast(1), atMost(8))}. */
  public StringDomain ofLength(Bound... bounds) {
    int[] range = Bound.apply("ofLength", MAX, bounds);
    return new StringDomain(range[0], range[1], alphabet, average);
  }

  /** At least one code point. */
  public StringDomain nonEmpty() {
    return new StringDomain(Math.max(1, min), Math.max(1, max), alphabet, average);
  }

  /**
   * Strings of {@code alphabet}'s characters only: {@code strings().from("ACGT")}. Each is drawn as
   * often as another, so one given twice is drawn twice as often, and the first is the simplest,
   * the character a counterexample shrinks to. Its code points are its characters, a surrogate pair
   * as one.
   */
  public StringDomain from(String alphabet) {
    int[] points = alphabet.codePoints().toArray();
    if (points.length == 0) {
      throw new IllegalArgumentException("from() needs at least one character");
    }
    return new StringDomain(min, max, points, average);
  }

  /**
   * Strings {@code regex} matches in full, in Java's syntax: {@code
   * strings().matching("[A-Z]{3}-\\d{4}")}. Each alternative is as likely as another, the first the
   * simplest; a repeat is its least and about 7 more, unless it says its most; each character is as
   * likely as another its class holds, the simplest first, a counterexample shrinking toward {@code
   * a}, then the letters, then digits. A part that constrains a match without drawing a character,
   * such as a lookahead, a back reference or a word boundary, is refused, naming it. The regex sets
   * the length and the characters, so it takes no bounds or alphabet of its own.
   */
  public Domain<String> matching(String regex) {
    if (min != 0 || max != MAX || alphabet != null || !Double.isNaN(average)) {
      throw new IllegalArgumentException(
          "matching() sets a string's length and characters itself: call it on strings() alone");
    }
    return new Matching(regex);
  }

  /**
   * About {@code n} code points on average, within the bounds: {@code strings().averageLength(30)}.
   * Without it, a string is its minimum and about 7 more. The longest bound still cuts a draw off,
   * so an average near it comes out a little shorter.
   */
  public StringDomain averageLength(double n) {
    if (!(n >= 0) || Double.isInfinite(n)) {
      throw new IllegalArgumentException("averageLength() needs a length of 0 or more, not " + n);
    }
    return new StringDomain(min, max, alphabet, n);
  }

  @Override
  String shape() {
    return "strings["
        + min
        + ","
        + max
        + (alphabet == null ? "" : "," + new String(alphabet, 0, alphabet.length))
        + "]"
        + SizedDomain.averaged(average);
  }

  @Override
  String drawFrom(Source d) {
    var out = new StringBuilder();
    int length = 0;
    while (length < min || (length < max && d.flag(SizedDomain.more(average, min)))) {
      out.appendCodePoint(
          alphabet == null ? codePoint(d) : alphabet[(int) d.even(alphabet.length - 1)]);
      length++;
    }
    return out.toString();
  }

  /**
   * Letters, digits, the rest of printable ASCII, controls, then all others; at random, an edge
   * character one time in four.
   */
  static int codePoint(Source d) {
    return pointAt((int) d.choice(CODE_POINTS - 1, EDGE_CHOICES, EDGE));
  }

  /** The choice of the last character of the Basic Multilingual Plane, U+FFFF, in the order. */
  private static final int BMP_LAST = choiceOf(0xFFFF);

  /** The edge characters that are in the Basic Multilingual Plane. */
  private static final long[] BMP_EDGES =
      java.util.Arrays.stream(EDGE_CHOICES).filter(choice -> choice <= BMP_LAST).toArray();

  /**
   * A character of the Basic Multilingual Plane, one Java {@code char}, in strings' order, never a
   * lone surrogate; at random, an edge character one time in four.
   */
  static int bmpCodePoint(Source d) {
    return pointAt((int) d.choice(BMP_LAST, BMP_EDGES, EDGE));
  }

  /** The code point at {@code index} in the order. */
  static int pointAt(int index) {
    if (index < ASCII.length()) {
      return ASCII.charAt(index);
    }
    index -= ASCII.length();
    if (index < CONTROLS) {
      return index < 32 ? index : 127;
    }
    int point = 128 + index - CONTROLS;
    return point >= Character.MIN_SURROGATE ? point + SURROGATES : point;
  }

  /** The choice that draws {@code point}: its place in the order, the inverse of pointAt. */
  static int choiceOf(int point) {
    int ascii = point < 128 ? ASCII.indexOf(point) : -1;
    if (ascii >= 0) {
      return ascii;
    }
    if (point < 32 || point == 127) {
      return ASCII.length() + (point == 127 ? 32 : point);
    }
    int above = point > Character.MAX_SURROGATE ? point - SURROGATES : point;
    return ASCII.length() + CONTROLS + above - 128;
  }
}
