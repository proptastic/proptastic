package io.proptastic;

import io.proptastic.core.TypedChoices;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * Targeted tries, for {@code target(score)} (decision 62): the first quarter of a run's tries are
 * drawn at random, and the best are kept with their choices. Every try after that takes the next
 * step of a label's {@link Climb}, the labels in turn. So a run climbs toward the inputs that score
 * highest, where a failure that random tries rarely reach may be.
 */
final class Targeting {
  private final Map<String, Climb> climbs = new LinkedHashMap<>();
  private final SplittableRandom random;
  private int turn;

  Targeting(SplittableRandom random) {
    this.random = random;
  }

  /** Whether any try has scored, so there's something to climb from. */
  boolean started() {
    return !climbs.isEmpty();
  }

  /** Keeps each label's score of a try, if it's among that label's best so far. */
  void scored(Map<String, Double> scores, TypedChoices drawn) {
    scores.forEach(
        (label, score) -> climbs.computeIfAbsent(label, any -> new Climb()).scored(score, drawn));
  }

  /** The best scores so far, by label, for the run's events. */
  Map<String, Double> scores() {
    var out = new LinkedHashMap<String, Double>();
    climbs.forEach((label, climb) -> out.put(label, climb.best()));
    return out;
  }

  /** The next try's choices: a step of a label's climb, the labels in turn. */
  TypedChoices next() {
    return new ArrayList<>(climbs.values()).get(turn++ % climbs.size()).next(random);
  }
}
