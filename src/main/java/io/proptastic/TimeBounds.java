package io.proptastic;

import io.proptastic.core.Plain;

/** What the date and time domains say of bounds with nothing between them. */
final class TimeBounds {
  private TimeBounds() {}

  /** {@code said} has no values, as {@code low} is after {@code high}. */
  static IllegalArgumentException empty(String said, Object low, Object high) {
    return new IllegalArgumentException(
        Plain.format(
            "proptastic: %s has no values, because %s is after %s.\nSwap the bounds, or drop one.",
            said, low, high));
  }
}
