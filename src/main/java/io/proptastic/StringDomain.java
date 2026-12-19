package io.proptastic;

import io.proptastic.core.Characters;
import io.proptastic.core.Spans;
import java.util.Arrays;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;

/// Strings of Unicode code points, lengths counted in code points. The simplest character is `a`;
/// after the letters come digits, the rest of printable ASCII, controls, then the rest of Unicode,
/// so a counterexample shrinks to the plainest characters that still fail.
///
/// At random, about one character in four is an edge character, where text handling breaks: the
/// characters escapes and separators use, whitespace beyond the space, the ends of ASCII and
/// Latin-1, characters past the Basic Multilingual Plane (a surrogate pair in a Java string),
/// combining marks and joiners, the bidi controls, letters whose case mapping changes their length
/// or script, regex and template syntax, digits other than ASCII's, a spreadsheet's formula
/// triggers, whole grapheme clusters such as a family emoji, and characters that look like others.
/// A string's first edge leans to a formula trigger, and sometimes the whole string is one whose
/// `hashCode` breaks code, `"polygenelubricants"` or `"Aa"`. Only the random draw leans to them: a
/// character is still one choice, its place in the order above, so shrinking lowers an edge
/// character toward plain ASCII as far as the failure allows, and a saved counterexample or corpus
/// entry decodes as it always did.
public final class StringDomain extends Domain<String> {
  /// The longest a string is unless its length is said.
  static final int MAX = 100;

  static final String ASCII =
      "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
          + " !\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~";

  /// Control characters, after the printable ones.
  private static final int CONTROLS = Characters.CONTROLS;

  /// How many surrogates there are, U+D800 to U+DFFF.
  static final int SURROGATES = 0x800;

  /// Every code point but the surrogates, in order: shrinking knows a character by this bound.
  static final int CODE_POINTS = Characters.COUNT;

  /// A character's chance of being an edge character, at random.
  static final double EDGE = 0.25;

  /// The edge characters, the likeliest to break text handling first.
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
    // letters whose case mapping changes their length or crosses scripts (decision 143)
    0x00DF,
    0x0130,
    0x0131,
    0x03A3,
    0x03C2,
    0x212A,
    0x017F,
    0xFB01,
    0x01C5,
    // what regular expressions and templates read as syntax (decision 144)
    '$',
    '{',
    '}',
    '(',
    ')',
    '[',
    ']',
    '.',
    '*',
    '+',
    '?',
    '^',
    '`',
    // digits other than ASCII's (decision 147)
    0x0660,
    0x0661,
    0x0662,
    0x0663,
    0x0664,
    0x0665,
    0x0666,
    0x0667,
    0x0668,
    0x0669,
    0x0966,
    0xFF10,
    0xFF11,
    0x00B2,
    // what a spreadsheet reads as a formula's start (decision 152)
    '=',
    '-',
    '@',
    0xFF1D,
    // characters that look like others, or fold to them (decision 156)
    0x1D2E,
    0xFF21,
    0x210C,
    0x0430,
    0x0391,
  };

  /// The edges of more than one character, whole grapheme clusters, between the formula triggers
  /// and the confusables in the edges' order (decision 155): a family, a flag, a thumb with a skin
  /// tone and a keycap.
  static final int[][] CLUSTERS = {
    {0x1F468, 0x200D, 0x1F469, 0x200D, 0x1F467},
    {0x1F1FA, 0x1F1F8},
    {0x1F44D, 0x1F3FD},
    {0x31, 0xFE0F, 0x20E3},
  };

  /// What a spreadsheet reads as a formula when it starts a cell, which a string's first edge leans
  /// to one time in 8 (decision 152).
  static final int[] TRIGGERS = {'=', '+', '-', '@', 0xFF1D, '\t', '\r'};

  /// How often a string's first edge character is a formula trigger.
  private static final double TRIGGER = 1.0 / 8;

  /// Whole strings whose `hashCode` breaks code: `Integer.MIN_VALUE`, 0, and two that collide,
  /// which a string whose first character is an edge is one time in 16 (decision 159).
  static final String[] HASHES = {"polygenelubricants", "f5a5a608", "Aa", "BB"};

  /// How often a string whose first character is an edge is one of [#HASHES].
  private static final double HASH = 1.0 / 16;

  /// The ends of the high and low surrogates, edges after every other with `.loneSurrogates()`
  /// (decision 163).
  static final int[] SURROGATE_EDGES = {0xD800, 0xDBFF, 0xDC00, 0xDFFF};

  /// Each edge character's choice, its place in the order.
  static final long[] EDGE_CHOICES =
      java.util.Arrays.stream(EDGES).mapToLong(StringDomain::choiceOf).toArray();

  /// Whitespace, as `nonBlank()` knows it: Unicode's White_Space characters and the four separators
  /// below the space Java's `Character.isWhitespace` adds, so a string of none but these is blank
  /// in every language's sense (decision 96).
  static final int[] WHITESPACE = {
    0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x1C, 0x1D, 0x1E, 0x1F, 0x20, 0x85, 0xA0, 0x1680, 0x2000, 0x2001,
    0x2002, 0x2003, 0x2004, 0x2005, 0x2006, 0x2007, 0x2008, 0x2009, 0x200A, 0x2028, 0x2029, 0x202F,
    0x205F, 0x3000
  };

  /// Line breaks, as `singleLine()` knows them: Unicode's mandatory breaks, line feed, the vertical
  /// tab, form feed, carriage return, next line and the line and paragraph separators (decision
  /// 96).
  static final int[] LINE_BREAKS = {0x0A, 0x0B, 0x0C, 0x0D, 0x85, 0x2028, 0x2029};

  /// The lengths, the alphabet and the words, as given.
  // Never hashed; equal only to say a string domain is strings() as it comes, whose alphabet is
  // null.
  @SuppressWarnings("ArrayRecordComponent")
  private record Spec(
      int min,
      int max,
      int @Nullable [] alphabet,
      double average,
      boolean blankless,
      boolean oneLine,
      boolean surrogates) {
    Spec {
      // a string that isn't blank has a character
      min = blankless ? Math.max(1, min) : min;
    }

    Spec with(int min, int max) {
      return new Spec(min, max, alphabet, average, blankless, oneLine, surrogates);
    }
  }

  private final Spec spec;

  /// The characters drawn: the alphabet's, or every code point, either without line breaks when
  /// asked.
  private final Letters letters;

  /// The characters a blank string's repair draws from: [#letters] without whitespace.
  private final Letters solid;

  StringDomain(int min, int max) {
    this(new Spec(min, max, null, Double.NaN, false, false, false));
  }

  private StringDomain(Spec spec) {
    this.spec = spec;
    var lines = spec.oneLine() ? LINE_BREAKS : new int[0];
    this.letters = Letters.of(spec.alphabet(), lines, spec.surrogates());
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

  /// Exactly `n` code points.
  ///
  /// ```java
  /// forAll(strings().ofLength(8))
  ///     .check(text -> assertEquals(8, text.codePointCount(0, text.length())));
  /// ```
  public StringDomain ofLength(int n) {
    return new StringDomain(spec.with(n, n));
  }

  /// One or two bounds: `ofLength(atLeast(1), atMost(8))`.
  ///
  /// ```java
  /// forAll(strings().ofLength(atLeast(1), atMost(8)))
  ///     .check(text -> assertFalse(text.isEmpty()));
  /// ```
  public StringDomain ofLength(Bound... bounds) {
    int[] range = Bound.apply("ofLength", MAX, bounds);
    return new StringDomain(spec.with(range[0], range[1]));
  }

  /// At least one code point.
  ///
  /// ```java
  /// forAll(strings().nonEmpty()).check(text -> assertFalse(text.isEmpty()));
  /// ```
  public StringDomain nonEmpty() {
    return new StringDomain(spec.with(Math.max(1, spec.min()), Math.max(1, spec.max())));
  }

  /// At least one character that isn't whitespace, so `text.isBlank()` is false in every language:
  /// built so, never filtered. A string drawn all whitespace has one of its characters, at a drawn
  /// place, drawn again from those that aren't, so no try is discarded and a counterexample shrinks
  /// to `"a"`. Whitespace is Unicode's White_Space and the separators below the space (decision
  /// 96).
  ///
  /// ```java
  /// forAll(strings().nonBlank()).check(text -> assertFalse(text.isBlank()));
  /// ```
  public StringDomain nonBlank() {
    return new StringDomain(
        new Spec(
            spec.min(),
            spec.max(),
            spec.alphabet(),
            spec.average(),
            true,
            spec.oneLine(),
            spec.surrogates()));
  }

  /// No line breaks: line feed, carriage return, the vertical tab, form feed, next line, and the
  /// line and paragraph separators are never drawn, left out by index rather than filtered
  /// (decision 96). Other awkward characters stay.
  ///
  /// ```java
  /// forAll(strings().singleLine()).check(line -> assertFalse(line.contains("\n")));
  /// ```
  public StringDomain singleLine() {
    return new StringDomain(
        new Spec(
            spec.min(),
            spec.max(),
            spec.alphabet(),
            spec.average(),
            spec.blankless(),
            true,
            spec.surrogates()));
  }

  /// Strings of the alphabets' characters only: `strings().from("ACGT")`, `strings().from(LETTERS,
  /// DIGITS)` with proptastic's named alphabets. Each character is drawn as often as another, so
  /// one given twice is drawn twice as often, and the first is the simplest, the character a
  /// counterexample shrinks to. Its code points are its characters, a surrogate pair as one. An
  /// alphabet turns off the awkward characters `strings()` leans to, so keep `strings()` where
  /// untrusted text comes in.
  ///
  /// ```java
  /// forAll(strings().from(DIGITS))
  ///     .check(digits -> assertTrue(digits.chars().allMatch(Character::isDigit)));
  /// ```
  public StringDomain from(String... alphabets) {
    int[] points = String.join("", alphabets).codePoints().toArray();
    if (points.length == 0) {
      throw new IllegalArgumentException("from() needs at least one character");
    }
    return new StringDomain(
        new Spec(
            spec.min(),
            spec.max(),
            points,
            spec.average(),
            spec.blankless(),
            spec.oneLine(),
            spec.surrogates()));
  }

  /// Strings `regex` matches in full, in Java's syntax: `strings().matching("[A-Z]{3}-\\d{4}")`.
  /// Each alternative is as likely as another, the first the simplest; a repeat is its least and
  /// about 7 more, unless it says its most; each character is as likely as another its class holds,
  /// the simplest first, a counterexample shrinking toward `a`, then the letters, then digits. A
  /// part that constrains a match without drawing a character, such as a lookahead, a back
  /// reference or a word boundary, is refused, naming it. The regex sets the length and the
  /// characters, so it takes no bounds or alphabet of its own.
  ///
  /// ```java
  /// forAll(strings().matching("[A-Z]{3}")).check(code -> assertEquals(3, code.length()));
  /// ```
  public Domain<String> matching(String regex) {
    if (!spec.equals(new Spec(0, MAX, null, Double.NaN, false, false, false))) {
      throw new IllegalArgumentException(
          "matching() sets a string's length and characters itself: call it on strings() alone");
    }
    return new Matching(regex);
  }

  /// About `n` code points on average, within the bounds: `strings().averageLength(30)`. Without
  /// it, a string is its minimum and about 7 more. The longest bound still cuts a draw off, so an
  /// average near it comes out a little shorter.
  ///
  /// ```java
  /// forAll(strings().averageLength(40))
  ///     .check(text -> assertEquals(text, String.valueOf(text.toCharArray())));
  /// ```
  public StringDomain averageLength(double n) {
    if (!(n >= 0) || Double.isInfinite(n)) {
      throw new IllegalArgumentException("averageLength() needs a length of 0 or more, not " + n);
    }
    return new StringDomain(
        new Spec(
            spec.min(),
            spec.max(),
            spec.alphabet(),
            n,
            spec.blankless(),
            spec.oneLine(),
            spec.surrogates()));
  }

  /// Strings that may hold half a surrogate pair alone, as a cut, a `char` loop or a lenient
  /// decoder leaves one: `strings().loneSurrogates()`. The 2,048 surrogates, U+D800 to U+DFFF, join
  /// strings' order at its end, after every code point, so they're the least simple characters, and
  /// U+D800, U+DBFF, U+DC00 and U+DFFF join the edge characters, after every other. A lone
  /// surrogate counts one toward a string's length, shrinks toward `a` as any character does, and
  /// prints escaped, as a character that can't be seen does. Without it, a string never holds one
  /// (decisions 84 and 163). Java's alone: other languages' strings can't hold one.
  ///
  /// ```java
  /// forAll(strings().loneSurrogates())
  ///     .check(text -> assertEquals(text, String.valueOf(text.toCharArray())));
  /// ```
  public StringDomain loneSurrogates() {
    return new StringDomain(
        new Spec(
            spec.min(),
            spec.max(),
            spec.alphabet(),
            spec.average(),
            spec.blankless(),
            spec.oneLine(),
            true));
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
        + (spec.surrogates() ? ".loneSurrogates" : "")
        + SizedDomain.averaged(spec.average());
  }

  @Override
  String drawFrom(Source d) {
    int depth = d.sizing();
    int string = d.open(Spans.Label.STRING);
    var text = d.near(this, text(d));
    d.close(string);
    d.sized(depth, Sizes.Kind.STRING, text.codePointCount(0, text.length()));
    return text;
  }

  /// `value` with one letter's case swapped, a law's near draw's neighbour (decision 171): of the
  /// letters whose case swaps, by the contract's table, and whose other case this domain draws, the
  /// one at `hint` mod their count; null for a string with none.
  @Override
  @Nullable String neighbour(String value, long hint) {
    int[] points = value.codePoints().toArray();
    int[] swapping = IntStream.range(0, points.length).filter(at -> swaps(points[at])).toArray();
    if (swapping.length == 0) {
      return null;
    }
    int at = swapping[(int) Long.remainderUnsigned(hint, swapping.length)];
    points[at] = CasePairs.other(points[at]);
    return new String(points, 0, points.length);
  }

  /// Whether `point`'s case swaps to a character this domain draws.
  private boolean swaps(int point) {
    int other = CasePairs.other(point);
    return other != point && letters.has(other);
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
      var all = letters.leaning();
      if (all != null) {
        leanToAnEdge(d, length, all);
      }
      int element = d.open(Spans.Label.ELEMENT, flag);
      int point = letters.plain(d);
      d.close(element);
      blank &= Arrays.binarySearch(WHITESPACE, point) >= 0;
      out.appendCodePoint(point);
      length++;
    }
    return spec.blankless() && blank ? mended(out.toString(), length, d) : out.toString();
  }

  /// At random, about one character in four, an edge, written as the choices that draw it, so a
  /// replay reads plain characters: one edge character, or a grapheme cluster where the string has
  /// room for all of it (decision 155). A string's first edge is a formula trigger one time in 8
  /// (decision 152), and the whole string one whose `hashCode` breaks code one time in 16, where
  /// its length bounds hold it (decision 159).
  private void leanToAnEdge(Source d, int length, CodePoints all) {
    int[] singles = all.edges();
    int pick = d.lean(EDGE, singles.length + CLUSTERS.length);
    if (pick < 0 || (length == 0 && leanFirst(d, all))) {
      return;
    }
    if (pick >= singles.length) {
      var cluster = CLUSTERS[pick - singles.length];
      // a cluster's characters are never left out: a single line leaves out only line breaks
      if (length + cluster.length <= spec.max()) {
        write(d, all.choices(cluster, length, spec.min()), false);
        return;
      }
      pick = d.lean(1, singles.length);
    }
    if (pick >= 0) {
      write(d, all.choices(new int[] {singles[pick]}, length, spec.min()), false);
    }
  }

  /// A first edge as a string whose hash breaks code, or a formula trigger; false for neither.
  private boolean leanFirst(Source d, CodePoints all) {
    int hash = d.lean(HASH, HASHES.length);
    if (hash >= 0) {
      var points = HASHES[hash].codePoints().toArray();
      // ASCII letters and digits, which every domain that leans draws
      if (points.length >= spec.min() && points.length <= spec.max()) {
        write(d, all.choices(points, 0, spec.min()), points.length < spec.max());
        return true;
      }
    }
    int trigger = d.lean(TRIGGER, TRIGGERS.length);
    return trigger >= 0
        && write(d, all.choices(new int[] {TRIGGERS[trigger]}, 0, spec.min()), false);
  }

  /// Writes `choices`, the end's flag after them if `end`: false, and nothing written, for none,
  /// where a character isn't one this domain draws.
  private static boolean write(Source d, long @Nullable [] choices, boolean end) {
    if (choices == null) {
      return false;
    }
    d.write(end ? Arrays.copyOf(choices, choices.length + 1) : choices);
    return true;
  }

  /// `text`, all whitespace, with a character at a drawn place drawn again from [#solid].
  private String mended(String text, int length, Source d) {
    int[] points = text.codePoints().toArray();
    points[(int) d.choice(length - 1L)] = solid.draw(d);
    return new String(points, 0, points.length);
  }

  /// Letters, digits, the rest of printable ASCII, controls, then all others; at random, an edge
  /// character one time in four.
  static int codePoint(Source d) {
    return CodePoints.ALL.draw(d);
  }

  /// The choice of the last character of the Basic Multilingual Plane, U+FFFF, in the order.
  private static final int BMP_LAST = choiceOf(0xFFFF);

  /// The edge characters that are in the Basic Multilingual Plane.
  private static final long[] BMP_EDGES =
      java.util.Arrays.stream(EDGE_CHOICES).filter(choice -> choice <= BMP_LAST).toArray();

  /// A character of the Basic Multilingual Plane, one Java `char`, in strings' order, never a lone
  /// surrogate; at random, an edge character one time in four.
  static int bmpCodePoint(Source d) {
    return pointAt((int) d.choice(BMP_LAST, BMP_EDGES, EDGE));
  }

  /// The code point at `index` in the order, the surrogates after every code point.
  static int pointAt(int index) {
    if (index >= CODE_POINTS) {
      return Character.MIN_SURROGATE + index - CODE_POINTS;
    }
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

  /// The choice that draws `point`: its place in the order, the inverse of pointAt.
  static int choiceOf(int point) {
    int ascii = point < 128 ? ASCII.indexOf(point) : -1;
    if (ascii >= 0) {
      return ascii;
    }
    if (point < 32 || point == 127) {
      return ASCII.length() + (point == 127 ? 32 : point);
    }
    if (point >= Character.MIN_SURROGATE && point <= Character.MAX_SURROGATE) {
      return CODE_POINTS + point - Character.MIN_SURROGATE;
    }
    int above = point > Character.MAX_SURROGATE ? point - SURROGATES : point;
    return ASCII.length() + CONTROLS + above - 128;
  }
}
