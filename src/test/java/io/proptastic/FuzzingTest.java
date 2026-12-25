package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.Choices;
import io.proptastic.core.Corpus;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.TypedChoices;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

/** The search fuzz's worker arms (decision 69), held here without the agent's probes. */
class FuzzingTest {
  @Test
  void anArmedSearchRunsInPlaceOfTheRandomTriesAndFindsByItsFreshDraws() {
    var progress = new ArrayList<Fuzzing.Progress>();
    Fuzzing.arm(new Fuzzing.Plan(null, 3, Duration.ofSeconds(5), progress::add));
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(integers().atLeast(0).atMost(50))
                    .check(number -> assertThat(number).isLessThan(40)));
    // a saved counterexample replays before any search, as in every run
    assertThat(failure.getMessage()).contains("number = 40");
  }

  @Test
  void aSearchForAnotherPropertyLeavesThisOneAsItWas() {
    Fuzzing.arm(new Fuzzing.Plan("Elsewhere#other()", 3, Duration.ofSeconds(5), progress -> {}));
    forAll(integers()).tries(10).check(number -> {});
    assertThat(Fuzzing.result()).isEmpty();
    // disarmed, so no later property here takes it
    Fuzzing.arm(new Fuzzing.Plan(null, 3, Duration.ZERO, progress -> {}));
    forAll(integers()).tries(1).check(number -> {});
  }

  @Test
  void aPlanEndsWithItsPropertyEvenWhenAnExampleFailsFirst() {
    Fuzzing.arm(new Fuzzing.Plan(null, 3, Duration.ofSeconds(5), progress -> {}));
    assertThrows(
        PropertyFailure.class,
        () -> forAll(integers()).example(1).check(number -> assertThat(number).isZero()));
    forAll(integers()).tries(5).check(number -> {});
    assertThat(Fuzzing.result()).isEmpty();
  }

  @Test
  void aStoppedSearchEndsAsIfItsTimeWereUp() {
    Fuzzing.arm(new Fuzzing.Plan(null, 4, Duration.ofMinutes(5), progress -> {}));
    Fuzzing.stop();
    forAll(integers()).check(number -> {});
    var result = Fuzzing.result().orElseThrow();
    assertThat(result.found()).isFalse();
    assertThat(result.progress().edgesLoaded()).isZero();
  }

  @Test
  void aCountEndsASearchAtExactlyThatManyTriesWithNoTimeLimit() {
    Fuzzing.arm(new Fuzzing.Plan(null, 5, Duration.ZERO, 300, progress -> {}, List.of()));
    forAll(integers()).check(number -> {});
    assertThat(Fuzzing.result().orElseThrow().progress().tries()).isEqualTo(300);
  }

  /**
   * Progress comes about once a second, the first a second in: a search of a few tries has none.
   */
  @Test
  void aSearchOverInLessThanASecondReportsNoProgress() {
    var progress = new ArrayList<Fuzzing.Progress>();
    Fuzzing.arm(new Fuzzing.Plan(null, 5, Duration.ZERO, 20, progress::add, List.of()));
    forAll(integers()).check(number -> {});
    assertThat(progress).isEmpty();
  }

  @Test
  void theInputsASearchStartsFromCountTowardItsTries() {
    var kept = TypedChoices.of(new long[] {3}, new long[] {9});
    var from = List.of(kept, kept, kept);
    Fuzzing.arm(new Fuzzing.Plan(null, 5, Duration.ZERO, 2, progress -> {}, from));
    forAll(integers().atLeast(0).atMost(9)).check(number -> {});
    assertThat(Fuzzing.result().orElseThrow().progress().tries()).isEqualTo(2);
  }

  @Test
  void eachInputASearchStartsFromRunsBeforeItsOwn() {
    var passes = TypedChoices.of(new long[] {0}, new long[] {1_000_000});
    var fails = TypedChoices.of(new long[] {777_777}, new long[] {1_000_000});
    Fuzzing.arm(
        new Fuzzing.Plan(null, 5, Duration.ZERO, 2, progress -> {}, List.of(passes, fails)));
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(integers().atLeast(0).atMost(1_000_000))
                    .check(number -> assertThat(number).isNotEqualTo(777_777)));
    assertThat(failure.getMessage()).contains("777777");
    assertThat(Fuzzing.result().orElseThrow().progress().tries()).isEqualTo(2);
  }

  /**
   * A search runs what the last one kept, then the corpus: here tries 1 and 2, then 3 and 4. A
   * failure on tries 3 or 4 is known, whatever it drew, and so is an entry's input on any other.
   */
  @Test
  void aFailureTheCorpusHeldIsKnown() {
    var kept = choice(1);
    var plan = new Fuzzing.Plan(null, 5, Duration.ZERO, 9, progress -> {}, List.of(kept, kept));
    var entries = List.of(entry(7), entry(8));
    var other = choice(5);
    assertThat(List.of(1, 2, 3, 4, 5, 6).stream().map(tried -> plan.known(entries, tried, other)))
        .containsExactly(false, false, true, true, false, false);
    assertThat(plan.known(entries, 1, choice(8))).isTrue();
    assertThat(plan.known(entries, 9, choice(7))).isTrue();
    assertThat(plan.known(List.of(), 3, other)).isFalse();
  }

  private static TypedChoices choice(long value) {
    return TypedChoices.of(new long[] {value}, new long[] {9});
  }

  private static Corpus.Entry entry(long value) {
    return new Corpus.Entry("x" + value, choice(value), "d");
  }

  @Test
  void aCountWithABudgetEndsAtWhicheverRunsOutFirst() {
    Fuzzing.arm(
        new Fuzzing.Plan(null, 6, Duration.ofMillis(20), 50_000_000, progress -> {}, List.of()));
    forAll(integers()).check(number -> {});
    assertThat(Fuzzing.result().orElseThrow().progress().tries()).isBetween(1L, 49_999_999L);
  }

  @Test
  void aHitCountFallsInAFeaturesBucket() {
    assertThat(
            List.of(1, 2, 3, 4, 7, 8, 15, 16, 31, 32, 127, 128, 255).stream().map(Features::bucket))
        .containsExactly(0, 1, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7);
    var features = new Features();
    var counts = new byte[Probes.SIZE];
    counts[9] = 1;
    assertThat(features.add(counts)).isTrue();
    assertThat(features.add(counts)).isFalse();
    counts[9] = 5;
    assertThat(features.add(counts)).isTrue();
    assertThat(features.count()).isEqualTo(2);
  }

  /** A probe come to from several others is one branch, or more would be reached than there are. */
  @Test
  void aBranchReachedFromSeveralOthersCountsOnce() {
    Probes.hit(77);
    Fuzzing.arm(new Fuzzing.Plan(null, 6, Duration.ofMinutes(1), 200, progress -> {}, List.of()));
    forAll(lists(integers().atLeast(1).atMost(3)).ofSize(5))
        .check(probes -> probes.forEach(Probes::hit));
    assertThat(Fuzzing.result().orElseThrow().progress().edgesReached()).isEqualTo(3);
  }

  @Test
  void aMutatedSequenceKeepsEachChoiceWithinItsBound() {
    var random = new SplittableRandom(5);
    var from = TypedChoices.of(new long[] {1, 7, 0, 200}, new long[] {1, 9, 1, 255});
    var other = TypedChoices.of(new long[] {1, 3, 1, 2, 0}, new long[] {1, 9, 1, 255, 1});
    for (int each = 0; each < 1_000; each++) {
      var mutated = Mutations.mutated(random, from, List.of(other));
      var values = mutated.values();
      var bounds = mutated.bounds();
      assertThat(values.length).isEqualTo(bounds.length);
      for (int at = 0; at < values.length; at++) {
        assertThat(Long.compareUnsigned(values[at], bounds[at])).isLessThanOrEqualTo(0);
      }
    }
    assertThat(
            Mutations.mutated(random, TypedChoices.of(new long[0], new long[0]), List.of(other))
                .values())
        .isNotNull();
  }

  /**
   * A compared number goes into an int's or a long's choice as the choice that draws it, not as the
   * choice itself: 1000 is choice 1999 and -1000 is 2000, as their choices go 0, 1, -1, 2…
   */
  @Test
  void aComparedNumberGoesIntoAnIntAsTheNumberItIs() {
    for (long compared : new long[] {1000, -1000}) {
      var dictionary = new Dictionary();
      dictionary.add(new long[] {compared}, new String[0]);
      assertThat(redrawn(dictionary, integers())).isEqualTo((int) compared);
      assertThat(redrawn(dictionary, longs())).isEqualTo(compared);
      assertThat(redrawn(dictionary, integers().atLeast(-5000).atMost(2000)))
          .isEqualTo((int) compared);
    }
    // a byte's 0 to 255 holds -54 only in two's complement, as before
    var bytes = new Whole(0, 255);
    assertThat(Dictionary.fitted(-54, 255, bytes::indexOf)).isEqualTo(0xCA);
    assertThat(Dictionary.fitted(1000, 255, bytes::indexOf)).isNull();
  }

  /** A value drawn from {@code domain}, the dictionary's number put in, then drawn again. */
  private static <T> T redrawn(Dictionary dictionary, Domain<T> domain) {
    var choices = Choices.random(new SplittableRandom(1));
    new Source(choices).draw(domain);
    var into = dictionary.into(new SplittableRandom(2), choices.drawn());
    return new Source(Choices.replay(into)).draw(domain);
  }

  /**
   * A byte read and compared signed, {@code bytes[0] != (byte) 0xCA}, keeps -54: it goes into a
   * byte's choice as 0xCA, under every seed, as into each wider choice in two's complement.
   */
  @Test
  void aNegativeComparedNumberGoesInInTwosComplement() {
    var dictionary = new Dictionary();
    dictionary.add(new long[] {-54}, new String[0]);
    var from = TypedChoices.of(new long[] {1, 0, 0}, new long[] {1, 255, 9});
    for (int seed = 0; seed < 50; seed++) {
      var into = dictionary.into(new SplittableRandom(seed), from);
      // the flag and the choice of 0 to 9 can't hold it
      assertThat(into.values()).containsExactly(1, 0xCA, 0);
    }
    assertThat(Dictionary.fitted(-54, 0xFFFF)).isEqualTo(0xFFCA);
    assertThat(Dictionary.fitted(-54, 0xFFFF_FFFFL)).isEqualTo(0xFFFF_FFCAL);
    assertThat(Dictionary.fitted(-54, -1)).isEqualTo(-54);
    // the least a byte holds, and one past it, which only wider choices hold
    assertThat(Dictionary.fitted(-128, 255)).isEqualTo(0x80);
    assertThat(Dictionary.fitted(-129, 255)).isNull();
    assertThat(Dictionary.fitted(-129, 0xFFFF)).isEqualTo(0xFF7F);
    assertThat(Dictionary.fitted(Long.MIN_VALUE, -1)).isEqualTo(Long.MIN_VALUE);
    // a choice no width of a type: 0 to 999 holds no negative number
    assertThat(Dictionary.fitted(-1, 999)).isNull();
    assertThat(Dictionary.fitted(7, 999)).isEqualTo(7);
    assertThat(Dictionary.fitted(1, 1)).isNull();
  }

  /**
   * The change to anywhere draws evenly in the choice's range: each of 0 to 9 about as often, not
   * the bound every time, and the top half of a long's choice too.
   */
  @Test
  void anywhereIsAnyValueInTheRangeAsLikely() {
    var random = new SplittableRandom(7);
    var counts = new int[10];
    for (int each = 0; each < 10_000; each++) {
      counts[(int) Mutations.anywhere(random, 9)]++;
    }
    for (var count : counts) {
      assertThat(count).isBetween(850, 1_150);
    }
    var top = 0;
    for (int each = 0; each < 1_000; each++) {
      long drawn = Mutations.anywhere(random, Long.MAX_VALUE);
      assertThat(drawn).isNotNegative();
      top += Long.compareUnsigned(Mutations.anywhere(random, -1L), Long.MIN_VALUE) >= 0 ? 1 : 0;
      long bound = Long.MIN_VALUE + 5;
      assertThat(Long.compareUnsigned(Mutations.anywhere(random, bound), bound))
          .isLessThanOrEqualTo(0);
    }
    assertThat(top).isBetween(400, 600);
    assertThat(Mutations.anywhere(random, 1_000)).isBetween(0L, 1_000L);
  }
}
