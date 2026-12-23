package io.proptastic.commands;

/**
 * A pattern {@code --only} or {@code --skip} takes, {@code *RoundTrip*}: each {@code *} is any run
 * of characters, none too, and every other character is itself, as properties' names hold {@code
 * .}, {@code (}, {@code $} and {@code ::} (decision 200).
 *
 * @param pattern the pattern as typed
 */
record Wildcard(String pattern) {
  /** Whether {@code typed} has a {@code *}, so it can be a pattern. */
  static boolean in(String typed) {
    return typed.indexOf('*') >= 0;
  }

  /** Whether the pattern is the whole of {@code name}. */
  boolean matches(String name) {
    int first = pattern.indexOf('*');
    if (first < 0) {
      return pattern.equals(name);
    }
    int last = pattern.lastIndexOf('*');
    if (!name.startsWith(pattern.substring(0, first))) {
      return false;
    }
    int from = first;
    for (var part : pattern.substring(first, last).split("\\*", -1)) {
      int found = name.indexOf(part, from);
      if (found < 0) {
        return false;
      }
      from = found + part.length();
    }
    var end = pattern.substring(last + 1);
    return name.length() - from >= end.length() && name.endsWith(end);
  }

  /** The pattern with a {@code *} at each end, which matches it anywhere in a name. */
  Wildcard wider() {
    return new Wildcard("*" + pattern.replaceAll("^\\*+|\\*+$", "") + "*");
  }
}
