package io.proptastic;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Optional;

/**
 * How sure a pass is, and of what: with no failure in {@code n} independent random draws, the share
 * of inputs drawn the same way that fail is below {@code 1 - 0.05^(1/n)} at 95% confidence, about
 * {@code 3/n} (the rule of three). It's a bound on the domains' distribution only. The inputs code
 * meets in use aren't drawn that way, so it says nothing of them, and the line says "drawn this
 * way" to keep that in view.
 */
final class HowSure {
  /** The confidence the bound is stated at. */
  static final double CONFIDENCE = 0.95;

  private HowSure() {}

  /**
   * {@code how sure: 0 of 100 tries failed, so under 3% of inputs drawn this way fail it (95%
   * confidence)}, or nothing when no random try ran, as with examples alone.
   */
  static Optional<String> line(int passed, String one, String many, String drawn) {
    if (passed <= 0) {
      return Optional.empty();
    }
    return Optional.of(
        "  how sure: 0 of %,d %s failed, so under %s%% of %s drawn this way fail it (%d%% confidence)"
            .formatted(
                passed,
                passed == 1 ? one : many,
                percent(bound(passed)),
                drawn,
                Math.round(CONFIDENCE * 100)));
  }

  /** The upper bound on the failing share, after {@code passed} draws with no failure. */
  static double bound(int passed) {
    return 1 - Math.pow(1 - CONFIDENCE, 1.0 / passed);
  }

  /** A share as a percentage, rounded up to two figures so "under" stays true: 0.0295 is 3. */
  static String percent(double share) {
    var rounded = new BigDecimal(share * 100).round(new MathContext(2, RoundingMode.CEILING));
    return rounded.stripTrailingZeros().toPlainString();
  }
}
