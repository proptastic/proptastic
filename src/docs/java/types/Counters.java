package types;

/** Code that keeps unsigned 64-bit counters in a {@code long}, as a wire format sends them. */
final class Counters {
  private Counters() {}

  // snippet: signed-compare
  /** Whether counter {@code a} is past {@code b}, both unsigned. */
  static boolean isPast(long a, long b) {
    return a > b;
  }

  // end snippet
}
