package io.proptastic.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Two full 64-bit choices lowered as one number, `[1, 0]` being 2^64 (decision 215). */
class WideLoweringTest {
  /** 2^63, half of 2^64, and 3 * 2^62. */
  private static final long HALF = 1L << 63;

  private static final long THREE_QUARTERS = 3L << 62;

  /** Every candidate run, in order. */
  private final List<List<Long>> ran = new ArrayList<>();

  /** What {@code start} shrinks to where only it and {@code alone} fail. */
  private List<Long> shrunk(List<Long> start, List<Long> alone) {
    var fails = Set.of(start, alone);
    var result =
        Shrinker.shrink(
            typed(start),
            Shrinker.Test.seeing(candidate -> {
              var values = listed(candidate);
              ran.add(values);
              return new Shrinker.Ran(candidate, fails.contains(values));
            }),
            Settings.SHRINK_BUDGET);
    return listed(result.choices());
  }

  private static TypedChoices typed(List<Long> values) {
    var full = new long[values.size()];
    Arrays.fill(full, -1);
    return TypedChoices.of(values.stream().mapToLong(Long::longValue).toArray(), full);
  }

  private static List<Long> listed(TypedChoices choices) {
    return Arrays.stream(choices.values()).boxed().toList();
  }

  /** Once 1 fails there's nothing odd below it, so no larger odd number is tried. */
  @Test
  void theLeastOddNumberIsTriedAlone() {
    assertThat(shrunk(List.of(1L, 3L), List.of(0L, 1L))).containsExactly(0L, 1L);
    assertThat(ran).doesNotContain(List.of(0L, THREE_QUARTERS + 1));
  }

  /**
   * Halfway from 0 to 2^64 + 2 is 2^63 + 1, an odd number; the even one beside it is 2^63, which
   * fails, so the search goes down from there and not up.
   */
  @Test
  void halvingAgainKeepsTheSign() {
    assertThat(shrunk(List.of(1L, 2L), List.of(0L, HALF))).containsExactly(0L, HALF);
    assertThat(ran).contains(List.of(0L, HALF >>> 1)).doesNotContain(List.of(0L, THREE_QUARTERS));
  }

  @Test
  void eightBelowIsTriedAndNineIsNot() {
    assertThat(shrunk(List.of(1L, 0L), List.of(0L, -8L))).containsExactly(0L, -8L);
    assertThat(shrunk(List.of(1L, 0L), List.of(0L, -9L))).containsExactly(1L, 0L);
  }

  @Test
  void noStepGoesBelowZero() {
    assertThat(shrunk(List.of(0L, 3L), List.of(9L, 9L))).containsExactly(0L, 3L);
    assertThat(ran).filteredOn(values -> values.size() == 2).allMatch(values -> values.get(0) == 0);
  }
}
