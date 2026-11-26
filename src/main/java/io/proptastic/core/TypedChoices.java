package io.proptastic.core;

/**
 * A choice sequence as the files proptastic keeps write it, each choice with its bound: {@code 1/1
 * 124/255 0/1}. A saved failure and a corpus entry both hold one.
 */
final class TypedChoices {
  final long[] choices;
  final long[] bounds;

  private TypedChoices(long[] choices, long[] bounds) {
    this.choices = choices;
    this.bounds = bounds;
  }

  /** Reads {@code said}; a choice written without its bound gets -1, any value. */
  static TypedChoices parse(String said) {
    var stripped = said.strip();
    var parts = stripped.isEmpty() ? new String[0] : stripped.split(" ");
    var choices = new long[parts.length];
    var bounds = new long[parts.length];
    for (int i = 0; i < parts.length; i++) {
      var typed = parts[i].split("/", 2);
      choices[i] = Long.parseUnsignedLong(typed[0]);
      bounds[i] = typed.length == 2 ? Long.parseUnsignedLong(typed[1]) : -1L;
    }
    return new TypedChoices(choices, bounds);
  }
}
