package patterns;

/** Names as people type them, tidied for display. */
final class Names {
  private Names() {}

  // snippet: tidy
  /** The name without spaces at either end, and one space between words. */
  static String tidy(String name) {
    return name.strip().replace("  ", " ");
  }

  // end snippet
}
