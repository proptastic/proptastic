package io.proptastic;

/**
 * Strings of Unicode code points, lengths counted in code points. The simplest character is {@code
 * a}; after the letters come digits, the rest of printable ASCII, controls, then the rest of
 * Unicode, so a counterexample shrinks to the plainest characters that still fail.
 */
public final class StringDomain extends Domain<String> {
  /** The longest a string is unless its length is said. */
  static final int MAX = 100;

  private static final String ASCII =
      "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
          + " !\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~";

  /** Control characters, after the printable ones. */
  private static final int CONTROLS = 33;

  private static final int SURROGATES = 0x800;

  private static final int CODE_POINTS =
      ASCII.length() + CONTROLS + (Character.MAX_CODE_POINT + 1 - 128 - SURROGATES);

  private final int min;
  private final int max;

  StringDomain(int min, int max) {
    this.min = min;
    this.max = max;
  }

  /** Exactly {@code n} code points. */
  public StringDomain ofLength(int n) {
    return new StringDomain(n, n);
  }

  /** One or two bounds: {@code ofLength(atLeast(1), atMost(8))}. */
  public StringDomain ofLength(Bound... bounds) {
    int[] range = Bound.apply("ofLength", MAX, bounds);
    return new StringDomain(range[0], range[1]);
  }

  /** At least one code point. */
  public StringDomain nonEmpty() {
    return new StringDomain(Math.max(1, min), Math.max(1, max));
  }

  @Override
  String shape() {
    return "strings[" + min + "," + max + "]";
  }

  @Override
  String drawFrom(Source d) {
    var out = new StringBuilder();
    int length = 0;
    while (length < min || (length < max && d.choices().flag(SizedDomain.MORE))) {
      out.appendCodePoint(codePoint(d));
      length++;
    }
    return out.toString();
  }

  /** Letters, digits, the rest of printable ASCII, controls, then all others. */
  static int codePoint(Source d) {
    int index = (int) d.choices().choice(CODE_POINTS - 1);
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
}
