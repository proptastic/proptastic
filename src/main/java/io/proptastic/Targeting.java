package io.proptastic;

import io.proptastic.core.TypedChoices;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * Targeted tries, for {@code target(score)} (decision 62): the first quarter of a run's tries are
 * drawn at random, and each one's score is kept with its choices. Every try after that takes the
 * best-scoring try so far, a label at a time, changes one to three of its choices a little or a
 * lot, and runs that: a try that scores higher becomes the best. So a run climbs toward the inputs
 * that score highest, where a failure that random tries rarely reach may be.
 */
final class Targeting {
  /** The best try for one label: its score and the choices that drew it. */
  private record Best(double score, TypedChoices drawn) {}

  private final Map<String, Best> best = new LinkedHashMap<>();
  private final SplittableRandom random;
  private int turn;

  Targeting(SplittableRandom random) {
    this.random = random;
  }

  /** Whether any try has scored, so there's something to climb from. */
  boolean started() {
    return !best.isEmpty();
  }

  /** Keeps each label's score of a try, if it's that label's best so far. */
  void scored(Map<String, Double> scores, TypedChoices drawn) {
    scores.forEach(
        (label, score) -> {
          var before = best.get(label);
          if (before == null || score > before.score()) {
            best.put(label, new Best(score, drawn));
          }
        });
  }

  /** The best scores so far, by label, for the run's events. */
  Map<String, Double> scores() {
    var out = new LinkedHashMap<String, Double>();
    best.forEach((label, each) -> out.put(label, each.score()));
    return out;
  }

  /** The next try's choices: a label's best try, a label in turn, one choice changed. */
  TypedChoices next() {
    List<Best> bests = new ArrayList<>(best.values());
    var from = bests.get(turn++ % bests.size()).drawn();
    var values = from.values().clone();
    var bounds = from.bounds();
    for (int change = random.nextInt(3); values.length > 0 && change >= 0; change--) {
      int at = random.nextInt(values.length);
      values[at] = changed(values[at], bounds[at]);
    }
    return TypedChoices.of(values, bounds);
  }

  private long changed(long value, long bound) {
    return Mutations.changed(random, value, bound);
  }
}
