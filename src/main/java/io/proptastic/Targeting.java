package io.proptastic;

import io.proptastic.core.TypedChoices;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * Targeted tries, for {@code target(score)} (decision 49): the first half of a run's tries are
 * drawn at random, and each one's score is kept with its choices. The second half each take the
 * best-scoring try so far, a label at a time, change one of its choices a little or a lot, and run
 * that: a try that scores higher becomes the best. So a run climbs toward the inputs that score
 * highest, where a failure that random tries rarely reach may be.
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

  /**
   * {@code value} changed within {@code [0, bound]}, unsigned: one up or down, a step of up to 16
   * either way, doubled, halved, to its bound or to 0, or anywhere: a choice's bound is where a
   * size or a number is largest, often where a score is.
   */
  private long changed(long value, long bound) {
    long moved =
        switch (random.nextInt(8)) {
          case 0 -> value + 1;
          case 1 -> value - 1;
          case 2 -> value + random.nextInt(1, 17);
          case 3 -> value - random.nextInt(1, 17);
          case 4 -> value * 2;
          case 5 -> value / 2;
          case 6 -> bound;
          default -> 0;
        };
    if (random.nextInt(8) == 0 || bound == 0) {
      moved = bound == 0 ? 0 : random.nextLong() & Long.MAX_VALUE;
    }
    boolean under = moved < 0 && value >= 0 && moved < value;
    if (under) {
      return 0;
    }
    return Long.compareUnsigned(moved, bound) > 0 ? bound : moved;
  }
}
