package io.proptastic;

import io.proptastic.core.Characters;
import io.proptastic.core.Spans;
import java.util.Arrays;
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

  static final String ASCII =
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
  static final long[] EDGE_CHOICES =
      java.util.Arrays.stream(EDGES).mapToLong(StringDomain::choiceOf).toArray();

  /**
   * Whitespace, as {@code nonBlank()} knows it: Unicode's White_Space characters and the four
   * separators below the space Java's {@code Character.isWhitespace} adds, so a string of none but
   * these is blank in every language's sense (decision 96).
   */
  static final int[] WHITESPACE = {
    0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x1C, 0x1D, 0x1E, 0x1F, 0x20, 0x85, 0xA0, 0x1680, 0x2000, 0x2001,
    0x2002, 0x2003, 0x2004, 0x2005, 0x2006, 0x2007, 0x2008, 0x2009, 0x200A, 0x2028, 0x2029, 0x202F,
    0x205F, 0x3000
  };

  /**
   * Line breaks, as {@code singleLine()} knows them: Unicode's mandatory breaks, line feed, the
   * vertical tab, form feed, carriage return, next line and the line and paragraph separators
   * (decision 96).
   */
  static final int[] LINE_BREAKS = {0x0A, 0x0B, 0x0C, 0x0D, 0x85, 0x2028, 0x2029};

  /** The lengths, the alphabet and the words, as given. */
  // Never hashed; equal only to say a string domain is strings() as it comes, whose alphabet is
  // null.
  @SuppressWarnings("ArrayRecordComponent")
  private record Spec(
      int min,
      int max,
      int @Nullable [] alphabet,
      double average,
      boolean blankless,
      boolean oneLine) {
    Spec {
      // a string that isn't blank has a character
      min = blankless ? Math.max(1, min) : min;
    }

    Spec with(int min, int max) {
      return new Spec(min, max, alphabet, average, blankless, oneLine);
    }
  }

  private final Spec spec;

  /**
   * The characters drawn: the alphabet's, or every code point, either without line breaks when
   * asked.
   */
  private final Letters letters;

  /** The characters a blank string's repair draws from: {@link #letters} without whitespace. */
  private final Letters solid;

  StringDomain(int min, int max) {
    this(new Spec(min, max, null, Double.NaN, false, false));
  }

  private StringDomain(Spec spec) {
    this.spec = spec;
    var lines = spec.oneLine() ? LINE_BREAKS : new int[0];
    this.letters = Letters.of(spec.alphabet(), lines);
    this.solid = spec.blankless() ? letters.without(WHITESPACE) : letters;
    if (spec.blankless() && (spec.max() < 1 || solid.none())) {
      throw new IllegalArgumentException(
          spec.max() < 1
              ? "nonBlank() needs room for a character: a longest length of 1 or more"
              : "nonBlank() needs a character that isn't whitespace in the alphabet");
    }
    if (letters.none()) {
      throw new IllegalArgumentException(
          "singleLine() leaves no characters: the alphabet is only line breaks");
    }
  }

  /** Exactly {@code n} code points. */
  public StringDomain ofLength(int n) {
    return new StringDomain(spec.with(n, n));
  }

  /** One or two bounds: {@code ofLength(atLeast(1), atMost(8))}. */
  public StringDomain ofLength(Bound... bounds) {
    int[] range = Bound.apply("ofLength", MAX, bounds);
    return new StringDomain(spec.with(range[0], range[1]));
  }

  /** At least one code point. */
  public StringDomain nonEmpty() {
    return new StringDomain(spec.with(Math.max(1, spec.min()), Math.max(1, spec.max())));
  }

  /**
   * At least one character that isn't whitespace, so {@code text.isBlank()} is false in every
   * language: built so, never filtered. A string drawn all whitespace has one of its characters, at
   * a drawn place, drawn again from those that aren't, so no try is discarded and a counterexample
   * shrinks to {@code "a"}. Whitespace is Unicode's White_Space and the separators below the space
   * (decision 96).
   */
  public StringDomain nonBlank() {
    return new StringDomain(
        new Spec(spec.min(), spec.max(), spec.alphabet(), spec.average(), true, spec.oneLine()));
  }

  /**
   * No line breaks: line feed, carriage return, the vertical tab, form feed, next line, and the
   * line and paragraph separators are never drawn, left out by index rather than filtered (decision
   * 96). Other awkward characters stay.
   */
  public StringDomain singleLine() {
    return new StringDomain(
        new Spec(spec.min(), spec.max(), spec.alphabet(), spec.average(), spec.blankless(), true));
  }

  /**
   * Strings of the alphabets' characters only: {@code strings().from("ACGT")}, {@code
   * strings().from(LETTERS, DIGITS)} with proptastic's named alphabets. Each character is drawn as
   * often as another, so one given twice is drawn twice as often, and the first is the simplest,
   * the character a counterexample shrinks to. Its code points are its characters, a surrogate pair
   * as one. An alphabet turns off the awkward characters {@code strings()} leans to, so keep {@code
   * strings()} where untrusted text comes in.
   */
  public StringDomain from(String... alphabets) {
    int[] points = String.join("", alphabets).codePoints().toArray();
    if (points.length == 0) {
      throw new IllegalArgumentException("from() needs at least one character");
    }
    return new StringDomain(
        new Spec(spec.min(), spec.max(), points, spec.average(), spec.blankless(), spec.oneLine()));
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
    if (!spec.equals(new Spec(0, MAX, null, Double.NaN, false, false))) {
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
    return new StringDomain(
        new Spec(spec.min(), spec.max(), spec.alphabet(), n, spec.blankless(), spec.oneLine()));
  }

  @Override
  String shape() {
    var alphabet = spec.alphabet();
    return "strings["
        + spec.min()
        + ","
        + spec.max()
        + (alphabet == null ? "" : "," + new String(alphabet, 0, alphabet.length))
        + "]"
        + (spec.blankless() ? ".nonBlank" : "")
        + (spec.oneLine() ? ".singleLine" : "")
        + SizedDomain.averaged(spec.average());
  }

  @Override
  String drawFrom(Source d) {
    int depth = d.sizing();
    int string = d.open(Spans.Label.STRING);
    var text = text(d);
    d.close(string);
    d.sized(depth, Sizes.Kind.STRING, text.codePointCount(0, text.length()));
    return text;
  }

  private String text(Source d) {
    var out = new StringBuilder();
    int length = 0;
    boolean blank = true;
    while (true) {
      int flag = d.mark();
      if (!(length < spec.min()
          || (length < spec.max() && d.flag(SizedDomain.more(spec.average(), spec.min()))))) {
        break;
      }
      int element = d.open(Spans.Label.ELEMENT, flag);
      int point = letters.draw(d);
      d.close(element);
      blank &= Arrays.binarySearch(WHITESPACE, point) >= 0;
      out.appendCodePoint(point);
      length++;
    }
    return spec.blankless() && blank ? mended(out.toString(), length, d) : out.toString();
  }

  /**
   * {@code text}, all whitespace, with a character at a drawn place drawn again from {@link
   * #solid}.
   */
  private String mended(String text, int length, Source d) {
    int[] points = text.codePoints().toArray();
    points[(int) d.choice(length - 1L)] = solid.draw(d);
    return new String(points, 0, points.length);
  }

  /**
   * Letters, digits, the rest of printable ASCII, controls, then all others; at random, an edge
   * character one time in four.
   */
  static int codePoint(Source d) {
    return CodePoints.ALL.draw(d);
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
