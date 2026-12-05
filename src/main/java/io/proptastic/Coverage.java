package io.proptastic;

import io.proptastic.core.HowSure;
import io.proptastic.core.Plain;
import io.proptastic.core.Report.Fact;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Whether the tries held each label {@code require} asked for often enough (decision 107, amending
 * 45): a sequential test that says a share is met or too rare only when the tries make it sure, and
 * otherwise says it can't tell.
 *
 * <p><b>The band.</b> {@code require(10, …)} asks for 10% of tries. A share drawn at exactly 10%
 * would, by chance alone, look short half the time, so no test can both fail every share below 10%
 * and never fail one at 10%. So the test has a tolerance: the threshold is {@value #TOLERANCE}
 * times the share asked, 9% here. A label is <em>too rare</em> only when the tries make sure its
 * share is below the threshold, and <em>enough</em> only when they make sure it's at or above it. A
 * share near the threshold is neither until enough tries tell, and a share asked for and met, 10%
 * here, sits a tenth of the way clear of it, so it is told apart in a bounded number of tries.
 *
 * <p><b>Sure, how sure.</b> After {@code n} tries a label held {@code k} times, a share {@code q =
 * k/n}. If the true share were {@code t}, the chance of a count as far from {@code t·n} as {@code
 * k}, or farther, is at most {@code exp(-n·D(q‖t))}, where {@code D(q‖t) = q·ln(q/t) +
 * (1-q)·ln((1-q)/(1-t))} is the relative entropy of the two shares: the Chernoff–Hoeffding bound,
 * which holds for every {@code n}, with no normal approximation, and is smaller still for a true
 * share farther from {@code k}. So when {@code q < t} and that chance is at most the level, a share
 * at or above {@code t} would rarely have looked so low: the label is too rare. When {@code q > t}
 * and the chance is at most the level, a share below {@code t} would rarely have looked so high:
 * the label is enough.
 *
 * <p><b>Looks, and the cap.</b> The run judges after the tries asked for, and while a label is
 * unsure draws as many again, doubling up to {@value #MORE} times the tries: at most {@value
 * #LOOKS} looks. Each look is at the level {@code certainty / }{@value #LOOKS}, so by the union
 * bound the chance that any look wrongly calls a label too rare, or wrongly calls it enough, is at
 * most {@code certainty} for each label in a run: {@code PROPTASTIC_CERTAINTY}, {@value
 * io.proptastic.core.Settings#CERTAINTY_BY_DEFAULT} unless said, one in a billion, the default
 * Haskell's QuickCheck gives its coverage check, with its tolerance of 0.9. A label once called
 * enough stays so: its look was already at the level. Still unsure at the cap, the label is
 * <em>incomplete</em>: never a silent pass. The run says so, with how sure it got, and fails on it
 * when {@code PROPTASTIC_INCOMPLETE=fail}.
 *
 * <p>When the tries were every value the draws can take, nothing was sampled, so a share below the
 * one asked, not the threshold, is too rare.
 */
final class Coverage {
  private Coverage() {}

  /** The threshold, as a share of the share asked: a tenth below it is still fine. */
  static final double TOLERANCE = 0.9;

  /**
   * The {@code !} line under a label too rare: how to draw it more often, or, for one input known
   * to be that case, an example, which runs every time. Never a seed: it pins one run's draws, and
   * silently stops reaching the case once any domain changes.
   */
  static final String HINT =
      "draw it more often: weighted(…), .edges(…), averageSize(…) or a domain of its own\n"
          + "or check one input you know every run: .example(…), in place of require";

  /** The {@code !} line under an incomplete label: what settles it. */
  static final String SETTLE =
      "more tries settle it, .tries(…), and so does drawing it more often: weighted(…),"
          + " .edges(…),\naverageSize(…), or a share asked for that the tries clear";

  /** The {@code !} line when an incomplete label passes: how to fail on it. */
  static final String TO_FAIL = "PROPTASTIC_INCOMPLETE=fail fails the property on it, as for CI";

  /** At most this many times the tries asked for, drawn while a share is unsure. */
  static final int MORE = 64;

  /** The most times a run judges: after the tries, then each doubling up to {@link #MORE}. */
  static final int LOOKS = Integer.numberOfTrailingZeros(MORE) + 1;

  /** Whether a label's share is told: too rare, enough, or not yet. */
  enum Standing {
    ENOUGH,
    TOO_RARE,
    UNSURE
  }

  /**
   * A label the tries can't yet tell: its count, what was asked, which way it leans, and {@code
   * chance}, the most the lean could be wrong, as the run's certainty counts it.
   */
  record Unsure(
      String label, int held, int tries, double asked, boolean leansShort, double chance) {
    /** Which way it leans, as an event says it: {@code neither} past even odds. */
    String leans() {
      if (chance > EVEN) {
        return "neither";
      }
      return leansShort ? "tooRare" : "enough";
    }
  }

  /** A lean wrong more often than this is no lean. */
  private static final double EVEN = 0.5;

  /** What the tries say of the labels asked for. */
  record Verdict(List<String> tooRare, List<Unsure> unsure) {
    boolean enough() {
      return tooRare.isEmpty() && unsure.isEmpty();
    }
  }

  /**
   * One run's judging: the labels asked for, how sure a call must be, and the labels already called
   * enough, which stay so.
   */
  static final class Judge {
    private final Map<String, Double> required;
    private final double certainty;
    private final boolean exact;
    private final Set<String> enough = new LinkedHashSet<>();

    /**
     * {@code exact} when the tries are every value the draws can take: a share below what was asked
     * is then too rare, as nothing was sampled.
     */
    Judge(Map<String, Double> required, double certainty, boolean exact) {
      this.required = required;
      this.certainty = certainty;
      this.exact = exact;
    }

    /** Each label asked for, judged on its count in {@code tries}. */
    Verdict look(Map<String, Integer> counts, int tries) {
      var tooRare = new ArrayList<String>();
      var unsure = new ArrayList<Unsure>();
      for (var asked : required.entrySet()) {
        var label = asked.getKey();
        int held = counts.getOrDefault(label, 0);
        double share = asked.getValue() / 100;
        if (tries == 0 || enough.contains(label)) {
          continue;
        }
        switch (standing(held, tries, share)) {
          case ENOUGH -> enough.add(label);
          case TOO_RARE -> tooRare.add(label);
          case UNSURE -> unsure.add(unsure(label, held, tries, asked.getValue()));
        }
      }
      return new Verdict(List.copyOf(tooRare), List.copyOf(unsure));
    }

    private Standing standing(int held, int tries, double share) {
      if (exact) {
        return (double) held / tries < share ? Standing.TOO_RARE : Standing.ENOUGH;
      }
      return Coverage.standing(held, tries, share, certainty);
    }
  }

  /**
   * A label the tries can't tell: which way it leans, and the chance the lean is wrong, as the
   * run's certainty counts it, over all its looks.
   */
  static Unsure unsure(String label, int held, int tries, double asked) {
    double threshold = TOLERANCE * asked / 100;
    return new Unsure(
        label,
        held,
        tries,
        asked,
        held < threshold * tries,
        Math.min(1, LOOKS * chance(held, tries, threshold)));
  }

  /**
   * {@code held} of {@code tries} against {@code share} asked, at one look of a run whose calls are
   * each wrong at most {@code certainty} of the time.
   */
  static Standing standing(int held, int tries, double share, double certainty) {
    double threshold = TOLERANCE * share;
    double level = certainty / LOOKS;
    if (chance(held, tries, threshold) > level) {
      return Standing.UNSURE;
    }
    return held < threshold * tries ? Standing.TOO_RARE : Standing.ENOUGH;
  }

  /**
   * The most chance that a true share on the far side of {@code threshold} gives a count as far to
   * this side as {@code held} of {@code tries}: {@code exp(-n·D(q‖t))}, Chernoff–Hoeffding's bound;
   * 1 when the count is at the threshold.
   */
  static double chance(int held, int tries, double threshold) {
    return Math.exp(-tries * divergence((double) held / tries, threshold));
  }

  /** The relative entropy {@code D(q‖t)} of a share {@code q} from {@code t}, in nats. */
  static double divergence(double observed, double threshold) {
    return part(observed, threshold) + part(1 - observed, 1 - threshold);
  }

  /** {@code a·ln(a/b)}, 0 when {@code a} is. */
  private static double part(double share, double against) {
    return share == 0 ? 0 : share * Math.log(share / against);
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

  /**
   * The labels still unsure at the cap as a pass's event records them, under {@code incomplete}:
   * each label's count, what was asked, which way it leans, the chance it got to and the one a call
   * needs.
   */
  static List<Map<String, Object>> recorded(List<Unsure> labels, double certainty) {
    var recorded = new ArrayList<Map<String, Object>>();
    for (var label : labels) {
      var entry = new LinkedHashMap<String, Object>();
      entry.put("label", label.label());
      entry.put("held", label.held());
      entry.put("tries", label.tries());
      entry.put("needs", label.asked());
      entry.put("leans", label.leans());
      entry.put("chance", label.chance());
      entry.put("certainty", certainty);
      recorded.add(entry);
    }
    return recorded;
  }

  /** The facts for labels still unsure at the cap: what each held, and which way it leans. */
  static List<Fact> incomplete(List<Unsure> labels, double certainty) {
    var facts = new ArrayList<Fact>();
    for (var label : labels) {
      var counted = told(label.label(), label.held(), label.tries(), label.asked());
      facts.add(new Fact("incomplete", counted));
      facts.add(new Fact("leaning", leaning(label, certainty)));
    }
    return facts;
  }

  /**
   * {@code too rare, wrong at most 1 time in 2,100; a call needs 1 in 1,000,000,000}: which way an
   * incomplete label leans, and how sure the tries got of it.
   */
  static String leaning(Unsure unsure, double certainty) {
    return HowSure.leaning(unsure.leans(), unsure.chance(), certainty);
  }
}
