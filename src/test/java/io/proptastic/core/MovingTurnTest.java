package io.proptastic.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.HashSet;
import org.junit.jupiter.api.Test;

/** A turn of moving amounts, before shrinking is stuck (decision 212). */
class MovingTurnTest {
  /**
   * A long list has very many pairs, so a turn that none of them helps stops at its share, and the
   * rest of the budget is still there for the passes after it.
   */
  @Test
  void aTurnThatHelpsNothingStopsAtItsShare() {
    var ones = new long[200];
    var bounds = new long[200];
    Arrays.fill(ones, 1);
    Arrays.fill(bounds, 255);
    var start = TypedChoices.of(ones, bounds);
    var passes = Shrinker.Test.seeing(candidate -> new Shrinker.Ran(null, false));
    assertThat(Together.moved(start, passes, 2_000, new HashSet<>()))
        .isEqualTo(new Shrinker.Result(start, 0, 100));
  }

  /**
   * What a shrink has tried is left out of a turn, which costs no run, and what a turn tries kept.
   */
  @Test
  void aTurnRunsNothingTriedBefore() {
    var start = TypedChoices.of(new long[] {6, 0}, new long[] {255, 255});
    var passes = Shrinker.Test.seeing(candidate -> new Shrinker.Ran(null, false));
    var tried = new HashSet<Object>();
    int first = Together.moved(start, passes, 2_000, tried).runs();
    assertThat(first).isPositive().isEqualTo(tried.size());
    assertThat(Together.moved(start, passes, 2_000, tried))
        .isEqualTo(new Shrinker.Result(start, 0, 0));
  }
}
