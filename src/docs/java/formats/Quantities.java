package formats;

import java.util.Optional;

/** Quantities typed into an order form. */
final class Quantities {
  private Quantities() {}

  // snippet: quantity-parse
  /** The quantity typed, or none if it isn't a whole number. */
  static Optional<Integer> parse(String text) {
    try {
      return Optional.of(Integer.parseInt(text.strip()));
    } catch (NumberFormatException notANumber) {
      return Optional.empty();
    }
  }

  // end snippet
}
