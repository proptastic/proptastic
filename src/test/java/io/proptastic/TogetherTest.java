package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.core.Choices;
import io.proptastic.core.Shrinker;
import io.proptastic.core.Spans;
import io.proptastic.core.Together;
import io.proptastic.core.TypedChoices;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The moves that change two places at once, tried once every other pass is stuck (decision 202).
 */
class TogetherTest {
  private static final Domain<Integer> BYTES = integers().atLeast(0).atMost(255);

  private static final Domain<List<Integer>> LISTS = lists(BYTES);

  /** The value the moves end at, what that cost, and in how many steps. */
  record Ended(Object value, int runs, int steps) {}

  /**
   * What the moves take {@code start}'s choices to, as a property drawing {@code domain} draws
   * them, within {@code budget} runs, each candidate failing where {@code fails} says.
   */
  private static <T> Ended from(Domain<T> domain, int budget, Predicate<T> fails, long... start) {
    var test =
        Shrinker.Test.seeing(candidate -> {
          var choices = Choices.spanned(candidate);
          var value = new Source(choices).draw(Spans.Label.DRAW, domain);
          return new Shrinker.Ran(choices.drawn(), fails.test(value));
        });
    var ran = test.run(TypedChoices.untyped(start));
    assertThat(ran.failed()).isTrue();
    var found = Together.together(Objects.requireNonNull(ran.drawn()), test, budget);
    var value = new Source(Choices.replay(found.choices())).draw(Spans.Label.DRAW, domain);
    return new Ended(value, found.runs(), found.steps());
  }

  /** The choices a list of {@code values} draws. */
  private static long[] list(List<Integer> values) {
    return Stream.concat(
            values.stream().flatMap(value -> Stream.of(1L, (long) value)), Stream.of(0L))
        .mapToLong(Long::longValue)
        .toArray();
  }

  private static Ended listed(List<Integer> start, List<Integer> other) {
    return from(LISTS, 100, list -> list.equals(start) || list.equals(other), list(start));
  }

  @Test
  void anElementGoesWithTheNumbersPastItLowered() {
    // all the numbers at once, then each alone
    assertThat(listed(List.of(0, 5, 4), List.of(4, 3))).isEqualTo(new Ended(List.of(4, 3), 1, 1));
    assertThat(listed(List.of(7, 5, 4), List.of(5, 3))).isEqualTo(new Ended(List.of(5, 3), 3, 1));
    // a later element, with a number before it
    assertThat(listed(List.of(7, 0, 4), List.of(6, 4))).isEqualTo(new Ended(List.of(6, 4), 3, 1));
  }

  record Pair(int left, int right) {
    boolean sumsTo100() {
      return left + right == 100;
    }
  }

  private static Ended pairs(int left, int right, Predicate<Pair> fails) {
    return from(domain(BYTES, BYTES, Pair::new), 100, fails, left, right);
  }

  @Test
  void anAmountMovesToTheNextNumber() {
    assertThat(pairs(40, 60, Pair::sumsTo100)).isEqualTo(new Ended(new Pair(0, 100), 1, 1));
    // an odd amount leaves one, as twos keep a number's sign; as much as fails, not all
    assertThat(pairs(41, 59, Pair::sumsTo100)).isEqualTo(new Ended(new Pair(1, 99), 1, 1));
    assertThat(pairs(40, 60, pair -> pair.left() >= 7 && pair.sumsTo100()))
        .isEqualTo(new Ended(new Pair(8, 92), 6, 3));
    // by one, where that's all there is
    var byOne = List.of(new Pair(1, 60), new Pair(0, 61));
    assertThat(pairs(1, 60, byOne::contains)).isEqualTo(new Ended(new Pair(0, 61), 1, 1));
    // an amount past the next one's bound stops at it, and one up to it goes whole
    assertThat(pairs(9, 250, pair -> pair.equals(new Pair(9, 250)) || pair.right() == 255))
        .isEqualTo(new Ended(new Pair(1, 255), 1, 1));
    assertThat(pairs(4, 251, pair -> pair.left() + pair.right() == 255))
        .isEqualTo(new Ended(new Pair(0, 255), 1, 1));
  }

  /** What a pair that must sum to 100 ends at, with one step's runs, and in how many of them. */
  private static Ended moved(Domain<Integer> left, Domain<Integer> right) {
    return from(domain(left, right, Pair::new), 1, Pair::sumsTo100, 39, 60);
  }

  /** From 1 and from 0 up to one most mean alike, though their choices' bounds differ. */
  @Test
  void anAmountMovesBetweenUnlikeMinimums() {
    var ones = integers().atLeast(1).atMost(255);
    assertThat(moved(ones, BYTES)).isEqualTo(new Ended(new Pair(2, 98), 1, 1));
    // numbers left out change nothing but the choices
    assertThat(moved(ones, BYTES.excluding(200))).isEqualTo(new Ended(new Pair(2, 98), 1, 1));
  }

  /** Below 0 a choice steps between the signs, so an amount off one isn't what the other gets. */
  @Test
  void noAmountMovesBetweenUnlikeRangesBelowZero() {
    var pairs =
        domain(integers().atLeast(-1).atMost(255), integers().atLeast(-2).atMost(255), Pair::new);
    // choices 61 and 42, and 1 and 102, which trading 60 gives
    var fails = List.of(new Pair(60, 40), new Pair(1, 100));
    assertThat(from(pairs, 1, fails::contains, 61, 42)).isEqualTo(new Ended(fails.get(0), 1, 0));
  }

  record Three(int first, int second, int third) {}

  @Test
  void neighbouringRunsSwapWhereThatPutsTheSmallerFirst() {
    var threes = domain(BYTES, BYTES, BYTES, Three::new);
    Predicate<Three> fails =
        three ->
            Stream.of(three.first(), three.second(), three.third())
                .sorted()
                .toList()
                .equals(List.of(2, 5, 9));
    var least = new Three(2, 5, 9);
    // one number past the two before it, and the last two alone
    assertThat(from(threes, 100, fails, 5, 9, 2)).isEqualTo(new Ended(least, 13, 1));
    assertThat(from(threes, 100, fails, 2, 9, 5)).isEqualTo(new Ended(least, 5, 1));
    // nothing to swap: its last fifteen runs trade one for one, or delete one and move another
    assertThat(from(threes, 100, fails, 2, 5, 9)).isEqualTo(new Ended(least, 22, 0));
  }

  private static final Domain<Pair> UNLIKE =
      domain(BYTES, integers().atLeast(0).atMost(999), Pair::new);

  @Test
  void numbersUnderUnlikeBoundsTradeOneNotAnAmount() {
    // as a date's day and its zone do: no more than one or two moves, and no place is swapped
    assertThat(from(UNLIKE, 2, Pair::sumsTo100, 60, 40))
        .isEqualTo(new Ended(new Pair(59, 41), 2, 1));
  }

  private static Ended unlike(int left, int right, Pair other) {
    var start = new Pair(left, right);
    return from(UNLIKE, 100, pair -> pair.equals(start) || pair.equals(other), left, right);
  }

  /** A number goes to 0 as a later one goes up by one; else down by one, that up by one or two. */
  @Test
  void aNumberIsLoweredAsALaterOneIsRaised() {
    assertThat(unlike(7, 3, new Pair(0, 4))).isEqualTo(new Ended(new Pair(0, 4), 1, 1));
    assertThat(unlike(7, 3, new Pair(6, 4))).isEqualTo(new Ended(new Pair(6, 4), 2, 1));
    assertThat(unlike(7, 3, new Pair(6, 5))).isEqualTo(new Ended(new Pair(6, 5), 3, 1));
    assertThat(unlike(2, 3, new Pair(1, 5))).isEqualTo(new Ended(new Pair(1, 5), 3, 1));
    // one lower than 1 is 0, which goes with one more alone, and nothing is lower than 0
    assertThat(unlike(1, 3, new Pair(0, 5))).isEqualTo(new Ended(new Pair(1, 3), 3, 0));
    assertThat(unlike(0, 3, new Pair(0, 4))).isEqualTo(new Ended(new Pair(0, 3), 2, 0));
  }

  @Test
  void aChoiceIsRaisedNoFurtherThanItsBound() {
    // one from its bound: by one, never by two
    assertThat(unlike(7, 998, new Pair(9, 9))).isEqualTo(new Ended(new Pair(7, 998), 4, 0));
    assertThat(unlike(7, 999, new Pair(9, 9))).isEqualTo(new Ended(new Pair(7, 999), 2, 0));
    assertThat(unlike(7, 997, new Pair(6, 999))).isEqualTo(new Ended(new Pair(6, 999), 3, 1));
  }

  /** A run of choices goes as one after it moves by one, down before up. */
  @Test
  void aRunGoesAsAChoiceAfterItMovesByOne() {
    // the first number deleted, the next is the first, and the last is drawn at its simplest
    assertThat(unlike(50, 40, new Pair(39, 0))).isEqualTo(new Ended(new Pair(39, 0), 4, 1));
    assertThat(unlike(50, 40, new Pair(41, 0))).isEqualTo(new Ended(new Pair(41, 0), 5, 1));
    // an element with its flag, where the number left goes up
    assertThat(listed(List.of(5, 7), List.of(8)))
        .extracting(Ended::value, Ended::steps)
        .containsExactly(List.of(8), 1);
  }

  @Test
  void theLongestRunGoesFirst() {
    var fives = lists(integers().atLeast(1).atMost(255)).ofSize(5);
    // four numbers go as the last goes up, or one as the next does: the four go
    var fails = List.of(List.of(9, 2, 3, 4, 5), List.of(6, 1, 1, 1, 1), List.of(3, 3, 4, 5, 1));
    assertThat(from(fives, 400, fails::contains, 8, 1, 2, 3, 4))
        .extracting(Ended::value, Ended::steps)
        .containsExactly(List.of(6, 1, 1, 1, 1), 1);
  }

  @Test
  void aChoiceAfterADeletedRunMayPassItsOldBound() {
    // its bound was 255, and is 999 once the number before it goes
    var pairs = domain(integers().atLeast(0).atMost(999), BYTES, Pair::new);
    var fails = List.of(new Pair(300, 255), new Pair(256, 0));
    assertThat(from(pairs, 100, fails::contains, 300, 255))
        .extracting(Ended::value, Ended::steps)
        .containsExactly(new Pair(256, 0), 1);
  }

  @Test
  void noEdgeIsDrawnWhereAChoiceIsDeleted() {
    // any text fails, and "-" takes fewer choices than "0", as it's an edge
    assertThat(from(numerals(), 400, text -> true, 0, 0, 0))
        .extracting(Ended::value, Ended::steps)
        .containsExactly("0", 0);
  }

  @Test
  void aChoiceAfterADeletedRunNeverWraps() {
    // the largest choice, the least long, has none higher, and 0 none lower
    var pairs = domain(longs(), longs(), Longs::new);
    assertThat(from(pairs, 100, new Longs(0, Long.MIN_VALUE)::equals, 0, -1).runs()).isEqualTo(1);
    assertThat(from(pairs, 100, new Longs(0, 0)::equals, 0, 0).runs()).isEqualTo(1);
  }

  @Test
  void theFirstStepEndsTheMoves() {
    var threes = domain(BYTES, BYTES, BYTES, Three::new);
    // the last two could swap next, but every other pass goes first
    Predicate<Three> fails = three -> three.first() + three.second() + three.third() == 100;
    assertThat(from(threes, 100, fails, 10, 60, 30))
        .isEqualTo(new Ended(new Three(0, 70, 30), 1, 1));
    // by one too
    assertThat(from(threes, 100, fails, 1, 69, 30))
        .isEqualTo(new Ended(new Three(0, 70, 30), 1, 1));
  }

  record Longs(long left, long right) {}

  @Test
  void anAmountPastTheLargestNumberStopsAtIt() {
    // the choice at the bound is the least long, as choices step between a number's signs
    assertThat(
            from(
                domain(longs(), longs(), Longs::new),
                100,
                pair ->
                    pair.right() == Long.MIN_VALUE || pair.equals(new Longs(5, Long.MIN_VALUE + 3)),
                9,
                -6))
        .isEqualTo(new Ended(new Longs(1, Long.MIN_VALUE), 1, 1));
  }

  @Test
  void aMoveLooksAtNoMoreThan400Candidates() {
    // deleting any of the nines is one candidate, but each is looked at: 20 times 21
    var start = Stream.concat(Collections.nCopies(20, 9).stream(), Stream.of(5)).toList();
    var eights = Collections.nCopies(20, 8);
    assertThat(from(LISTS, 2_000, list -> list.equals(start) || list.equals(eights), list(start)))
        .extracting(Ended::value, Ended::steps)
        .containsExactly(start, 0);
  }

  @Test
  void anElementAloneIsNotDeletedWithNothingToLower() {
    // every pass before these tried that: its first four runs are swaps
    var zeros = List.of(0, 0);
    assertThat(from(LISTS, 100, zeros::equals, list(zeros))).isEqualTo(new Ended(zeros, 24, 0));
  }

  @Test
  void nothingRunsPastTheBudget() {
    var nines = Collections.nCopies(40, 9);
    Predicate<List<Integer>> same = nines::equals;
    assertThat(from(LISTS, 5, same, list(nines))).isEqualTo(new Ended(nines, 5, 0));
    // a long input has more pairs than the moves' own limit
    assertThat(from(LISTS, 2_000, same, list(nines))).isEqualTo(new Ended(nines, 400, 0));
  }
}
