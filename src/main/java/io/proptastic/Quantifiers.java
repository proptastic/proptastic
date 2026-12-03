package io.proptastic;

/** A regular expression's quantifier, read where it may be: its least and most, -1 for no most. */
final class Quantifiers {
  private Quantifiers() {}

  /** The bounds of the quantifier at the reader, moving past it, or none when there isn't one. */
  static int[] read(Regex regex) {
    if (regex.peekIs('*')) {
      regex.next();
      return new int[] {0, -1};
    }
    if (regex.peekIs('+')) {
      regex.next();
      return new int[] {1, -1};
    }
    if (regex.peekIs('?')) {
      regex.next();
      return new int[] {0, 1};
    }
    return regex.peekIs('{') ? braces(regex) : new int[0];
  }

  /** {@code {n}}, {@code {n,}} or {@code {n,m}}; a brace that isn't one is left as it is. */
  private static int[] braces(Regex regex) {
    String text = regex.text();
    int close = text.indexOf('}', regex.position());
    if (close < 0) {
      return new int[0];
    }
    String inside = text.substring(regex.position() + 1, close);
    if (!inside.matches("\\d+(,\\d*)?")) {
      return new int[0];
    }
    regex.moveTo(close + 1);
    int comma = inside.indexOf(',');
    if (comma < 0) {
      int exactly = Integer.parseInt(inside);
      return new int[] {exactly, exactly};
    }
    int least = Integer.parseInt(inside.substring(0, comma));
    String most = inside.substring(comma + 1);
    return new int[] {least, most.isEmpty() ? -1 : Integer.parseInt(most)};
  }
}
