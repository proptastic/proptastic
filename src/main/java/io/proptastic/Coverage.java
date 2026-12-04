package io.proptastic;

import io.proptastic.core.HowSure;
import io.proptastic.core.Plain;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Whether the tries held each label {@code require} asked for often enough (decision 45). A label
 * is too rare only when the tries make that sure: the share's upper bound, a Wilson score interval
 * at {@value #Z} standard deviations, about 1 in 2,000 that a share truly as high as asked looks
 * this low, is below what {@code require} asked for. A share at or above it is enough. One below it
 * but not surely so is unsure, and the run draws more tries, up to {@value #MORE} times as many, to
 * tell; still unsure then, it passes, as a false failure is worse than a share a little short.
 */
final class Coverage {
  private Coverage() {}

  /** How many standard deviations the bound is drawn at: one-sided, about 99.95%. */
  static final double Z = 3.29;

  /**
   * The {@code !} line under a label too rare: how to draw it more often, or, for one input known
   * to be that case, an example, which runs every time. Never a seed: it pins one run's draws, and
   * silently stops reaching the case once any domain changes.
   */
  static final String HINT =
      "draw it more often: weighted(…), .edges(…), averageSize(…) or a domain of its own\n"
          + "or check one input you know every run: .example(…), in place of require";

  /** At most this many times the tries asked for, drawn while a share is unsure. */
  static final int MORE = 16;

  /** What the tries say of the labels asked for. */
  record Verdict(List<String> tooRare, boolean unsure) {
    boolean enough() {
      return tooRare.isEmpty() && !unsure;
    }
  }

  /** Each label asked for, judged on its count in {@code tries}. */
  static Verdict judge(Map<String, Double> required, Map<String, Integer> counts, int tries) {
    return judge(required, counts, tries, false);
  }

  /**
   * As {@link #judge(Map, Map, int)}, but {@code exact} when the tries were every value the draws
   * can take: a share below what was asked is then too rare, as nothing was sampled.
   */
  static Verdict judge(
      Map<String, Double> required, Map<String, Integer> counts, int tries, boolean exact) {
    var tooRare = new ArrayList<String>();
    boolean unsure = false;
    for (var asked : required.entrySet()) {
      int held = counts.getOrDefault(asked.getKey(), 0);
      double share = asked.getValue() / 100;
      if (tries == 0 || (double) held / tries >= share) {
        continue;
      }
      if (exact || upper(held, tries) < share) {
        tooRare.add(asked.getKey());
      } else {
        unsure = true;
      }
    }
    return new Verdict(List.copyOf(tooRare), unsure);
  }

  /** The Wilson score interval's upper end for {@code held} of {@code tries}, at {@link #Z}. */
  static double upper(int held, int tries) {
    double squared = Z * Z;
    double observed = (double) held / tries;
    double centre = (observed + squared / (2.0 * tries)) / (1 + squared / tries);
    double spread =
        Z
            * Math.sqrt(observed * (1 - observed) / tries + squared / (4.0 * tries * tries))
            / (1 + squared / tries);
    return centre + spread;
  }

  /**
   * {@code "a full basket" in 3 of 1,600 tries (0.2%), needs 10%}: a label too rare, as the failure
   * says it.
   */
  static String told(String label, int held, int tries, double asked) {
    return Plain.format(
        "\"%s\" in %,d of %,d tries (%s%%), needs %s%%",
        label, held, tries, HowSure.exact((double) held / tries), HowSure.exact(asked / 100));
  }
}
