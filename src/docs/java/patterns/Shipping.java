package patterns;

/** What it costs to send a parcel. */
final class Shipping {
  private Shipping() {}

  // snippet: shipping
  static int costInCents(int weightInGrams) {
    if (weightInGrams <= 1_000) {
      return 400;
    }
    if (weightInGrams <= 5_000) {
      return 900;
    }
    return 400 + 50 * (weightInGrams / 1_000);
  }

  // end snippet
}
