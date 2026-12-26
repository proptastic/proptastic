package io.proptastic.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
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

  /**
   * A kept move may read other choices lower, as a list that ends sooner does: the search for the
   * most to move goes on from there, not from where it began.
   */
  @Test
  void eachStepIsFromTheBestSoFar() {
    var bounds = new long[] {255, 255, 1};
    var thirds = new ArrayList<Long>();
    var test =
        Shrinker.Test.seeing(candidate -> {
          thirds.add(candidate.value(2));
          boolean failed = candidate.value(0) >= 3;
          return new Shrinker.Ran(candidate.with(2, 0), failed);
        });
    var start = TypedChoices.of(new long[] {60, 0, 1}, bounds);
    var found = Together.moved(start, test, 2_000, new HashSet<>());
    assertThat(found.choices().values()).startsWith(3).endsWith(0);
    // the first moves all of it, and passes; the next moves half, and is kept
    assertThat(thirds.subList(0, 2)).containsOnly(1L);
    assertThat(thirds.subList(2, thirds.size())).isNotEmpty().containsOnly(0L);
  }

  /**
   * A kept move may also end the input before the number moved to: then there's no more to move.
   */
  @Test
  void aMoveThatEndsTheInputIsTheLast() {
    var test =
        Shrinker.Test.seeing(
            candidate -> new Shrinker.Ran(candidate.slice(0, 1), candidate.value(0) >= 3));
    var start = TypedChoices.of(new long[] {60, 0}, new long[] {255, 255});
    var found = Together.moved(start, test, 2_000, new HashSet<>());
    // all of it passes, half is kept, and what's left has nowhere to go
    assertThat(found.choices().values()).containsExactly(30);
    assertThat(found.runs()).isEqualTo(2);
  }
}
