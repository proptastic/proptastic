package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.core.Choices;
import io.proptastic.core.Shrinker;
import io.proptastic.core.Spans;
import io.proptastic.core.TypedChoices;
import java.util.List;
import java.util.function.BiPredicate;
import org.junit.jupiter.api.Test;

/**
 * Shrinking brings a property's draws together once its other passes are stuck (decision 193):
 * where two are drawn alike, equal, one or two choices apart, or lowered together, so a failure
 * that needs them related shrinks past where lowering one at a time stops. A candidate is kept only
 * where it fails and is simpler.
 */
class RelateTest {
  /** The bound an int's one choice is drawn under. */
  private static final long INT = 0xFFFF_FFFFL;

  /** The choices that draw `first` and `second` from `integers()`. */
  private static TypedChoices ints(int first, int second) {
    return TypedChoices.of(
        new long[] {integers().plainChoices(first)[0], integers().plainChoices(second)[0]},
        new long[] {INT, INT});
  }

  /** A test of two ints drawn as a property's draws, failing where `fails` says. */
  private static Shrinker.Test failing(BiPredicate<Integer, Integer> fails) {
    return Shrinker.Test.seeing(candidate -> {
      var choices = Choices.spanned(candidate);
      var source = new Source(choices);
      int left = source.draw(Spans.Label.DRAW, integers());
      int right = source.draw(Spans.Label.DRAW, integers());
      return new Shrinker.Ran(choices.drawn(), fails.test(left, right));
    });
  }

  /** What `test` draws from `choices`, each draw's span kept, as a failure found gives them. */
  private static TypedChoices drawnBy(Shrinker.Test test, TypedChoices choices) {
    return java.util.Objects.requireNonNull(test.run(choices).drawn());
  }

  /** The two ints `choices` draw. */
  private static List<Integer> drawn(TypedChoices choices) {
    var source = new Source(Choices.replay(choices));
    return List.of(source.draw(integers()), source.draw(integers()));
  }

  @Test
  void drawsOneApartShrinkTogetherToTheLeast() {
    var test = failing((left, right) -> right == left + 1);
    var start = ints(Integer.MAX_VALUE, Integer.MIN_VALUE);
    var plain = Shrinker.shrink(drawnBy(test, start), test, 2_000);
    assertThat(drawn(plain.choices())).isEqualTo(List.of(Integer.MAX_VALUE, Integer.MIN_VALUE));
    var related = Shrinker.shrinkRelated(drawnBy(test, start), test, 2_000);
    assertThat(drawn(related.choices())).isEqualTo(List.of(0, 1));
    assertThat(related.steps()).isGreaterThan(plain.steps());
    assertThat(related.runs()).isLessThanOrEqualTo(2_000);
  }

  @Test
  void aNegationShrinksToTheLeastPair() {
    var test = failing((left, right) -> left != 0 && right == -left);
    var related = Shrinker.shrinkRelated(drawnBy(test, ints(1000, -1000)), test, 2_000);
    assertThat(drawn(related.choices())).isEqualTo(List.of(1, -1));
  }

  @Test
  void equalDrawsFarApartAreBroughtTogether() {
    var test = failing((left, right) -> left.equals(right) && left > 5);
    var related = Shrinker.shrinkRelated(drawnBy(test, ints(700_000, 700_000)), test, 2_000);
    assertThat(drawn(related.choices())).isEqualTo(List.of(6, 6));
  }

  /** Only one input fails: no candidate is smaller and fails, so it stays. */
  @Test
  void nothingLargerOrPassingIsKept() {
    var test = failing((left, right) -> left == 5 && right == 3);
    var related = Shrinker.shrinkRelated(drawnBy(test, ints(5, 3)), test, 2_000);
    assertThat(drawn(related.choices())).isEqualTo(List.of(5, 3));
    assertThat(related.steps()).isZero();
  }

  @Test
  void theBudgetHolds() {
    var test = failing((left, right) -> right == left + 1);
    var related =
        Shrinker.shrinkRelated(drawnBy(test, ints(Integer.MAX_VALUE, Integer.MIN_VALUE)), test, 40);
    assertThat(related.runs()).isLessThanOrEqualTo(40);
  }

  /** Each stage has what the ones before it left of the budget, so none runs past it. */
  @Test
  void theBudgetHoldsWhereverItRunsOut() {
    var test = failing((left, right) -> right == left + 1);
    var start = drawnBy(test, ints(Integer.MAX_VALUE, Integer.MIN_VALUE));
    int whole = Shrinker.shrinkRelated(start, test, 2_000).runs();
    for (int budget = 0; budget < whole; budget++) {
      assertThat(Shrinker.shrinkRelated(start, test, budget).runs())
          .as("runs within %d", budget)
          .isLessThanOrEqualTo(budget);
    }
  }

  /** Draws under other bounds mean other things, so they're left as they are. */
  @Test
  void drawsNotDrawnAlikeAreLeftApart() {
    var test =
        Shrinker.Test.seeing(candidate -> {
          var choices = Choices.spanned(candidate);
          var source = new Source(choices);
          int left = source.draw(Spans.Label.DRAW, integers());
          int right = source.draw(Spans.Label.DRAW, integers().atLeast(-1000).atMost(1000));
          return new Shrinker.Ran(choices.drawn(), right == left + 1);
        });
    var start =
        TypedChoices.of(
            new long[] {
              integers().plainChoices(500)[0],
              integers().atLeast(-1000).atMost(1000).plainChoices(501)[0]
            },
            new long[] {INT, 2000});
    var related = Shrinker.shrinkRelated(drawnBy(test, start), test, 2_000);
    var plain = Shrinker.shrink(drawnBy(test, start), test, 2_000);
    assertThat(related.choices()).isEqualTo(plain.choices());
  }

  /** A record's fields, as its one draw is, are brought together as several draws are. */
  @Test
  void aRecordsFieldsAreBroughtTogether() {
    var pairs = domain(integers(), integers(), RelateTest.Pair::new);
    var test =
        Shrinker.Test.seeing(candidate -> {
          var choices = Choices.spanned(candidate);
          var pair = new Source(choices).draw(Spans.Label.DRAW, pairs);
          return new Shrinker.Ran(choices.drawn(), pair.right() == pair.left() + 1);
        });
    var related =
        Shrinker.shrinkRelated(
            drawnBy(test, ints(Integer.MAX_VALUE, Integer.MIN_VALUE)), test, 2_000);
    assertThat(new Source(Choices.replay(related.choices())).draw(pairs)).isEqualTo(new Pair(0, 1));
  }

  record Pair(int left, int right) {}
}
