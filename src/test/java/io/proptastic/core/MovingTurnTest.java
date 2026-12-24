package io.proptastic.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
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
    assertThat(Together.moved(start, passes, 2_000)).isEqualTo(new Shrinker.Result(start, 0, 100));
  }
}
