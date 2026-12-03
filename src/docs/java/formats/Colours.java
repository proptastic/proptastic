package formats;

/** A colour parser's one rule here: `#rgb` and `#rgba` are the short forms. */
final class Colours {
  private Colours() {}

  static boolean isShort(String colour) {
    return colour.length() == 4 || colour.length() == 5;
  }
}
