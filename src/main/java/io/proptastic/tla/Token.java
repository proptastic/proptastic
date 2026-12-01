package io.proptastic.tla;

/**
 * A token of a TLA+ expression, where it starts in the source, and whether it's the first on its
 * line: TLA+ reads a bulleted {@code \/} list by its columns.
 */
record Token(String text, int start, int end, int line, int column, boolean first) {
  boolean is(String what) {
    return text.equals(what);
  }

  boolean identifier() {
    return Character.isLetter(text.charAt(0)) || text.charAt(0) == '_';
  }
}
