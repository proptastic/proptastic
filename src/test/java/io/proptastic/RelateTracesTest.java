package io.proptastic;

import static io.proptastic.Proptastic.*;
import static io.proptastic.Traces.assertTrace;
import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.core.Choices;
import io.proptastic.core.Shrinker;
import io.proptastic.core.Spans;
import io.proptastic.core.TypedChoices;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

/**
 * Each candidate shrinking tries once its shared passes are stuck, as it brings two draws together
 * (decision 193), and what it ends with, held to a trace: the higher made equal to the lower, or
 * one or two above; both lowered together, by twos then by ones; the lower set to its simplest and
 * the higher at it or just above; and the shared passes again from whatever it kept.
 */
class RelateTracesTest {
  /** A property's draws, failing where `fails` says, each candidate it runs written down. */
  private static final class Traced {
    private final List<Domain<?>> draws;
    private final Predicate<Object[]> fails;
    private final List<String> lines = new ArrayList<>();

    Traced(List<Domain<?>> draws, Predicate<Object[]> fails) {
      this.draws = draws;
      this.fails = fails;
    }

    Shrinker.Test test() {
      return Shrinker.Test.seeing(candidate -> {
        var choices = Choices.spanned(candidate);
        var values = values(choices);
        boolean failed = fails.test(values);
        lines.add(Arrays.deepToString(values) + (failed ? " fails" : " passes"));
        return new Shrinker.Ran(choices.drawn(), failed);
      });
    }

    Object[] values(Choices choices) {
      var source = new Source(choices);
      var values = new Object[draws.size()];
      for (int place = 0; place < values.length; place++) {
        values[place] = source.draw(Spans.Label.DRAW, draws.get(place));
      }
      return values;
    }

    /** The choices that draw `values`, each draw's span kept, as a failure found gives them. */
    TypedChoices start(long... choices) {
      var replay = Choices.spanned(TypedChoices.untyped(choices));
      values(replay);
      return replay.drawn();
    }

    /** The trace of shrinking from `start` within `budget` runs, past the shared passes' first. */
    String trace(TypedChoices start, int budget) {
      var plain = Shrinker.shrink(start, test(), budget);
      lines.clear();
      var related = Shrinker.shrinkRelated(start, test(), budget);
      var trace = new StringBuilder();
      lines
          .subList(Math.min(plain.runs(), lines.size()), lines.size())
          .forEach(line -> trace.append(line).append('\n'));
      return trace.append(said(related)).toString();
    }

    String said(Shrinker.Result result) {
      return "ends at "
          + Arrays.deepToString(values(Choices.replay(result.choices())))
          + " after "
          + result.runs()
          + " runs, "
          + result.steps()
          + " steps\n";
    }
  }

  private static long choice(Domain<?> domain, Object value) {
    @SuppressWarnings("unchecked") // the value is the domain's own
    var typed = (Domain<Object>) domain;
    return typed.plainChoices(value)[0];
  }

  private static final Domain<Integer> INTS = integers();

  private static Traced ints(Predicate<int[]> fails) {
    return new Traced(
        List.of(INTS, INTS),
        values -> fails.test(new int[] {(Integer) values[0], (Integer) values[1]}));
  }

  @Test
  void drawsOneApartFromTheEndsOfTheRange() {
    var traced = ints(pair -> pair[1] == pair[0] + 1);
    var start = traced.start(choice(INTS, Integer.MAX_VALUE), choice(INTS, Integer.MIN_VALUE));
    assertTrace("adjacent", traced.trace(start, 2_000));
  }

  @Test
  void drawsNegated() {
    var traced = ints(pair -> pair[0] != 0 && pair[1] == -pair[0]);
    assertTrace(
        "negated", traced.trace(traced.start(choice(INTS, 1000), choice(INTS, -1000)), 2_000));
  }

  @Test
  void equalDrawsFarApart() {
    var traced = ints(pair -> pair[0] == pair[1] && pair[0] > 5);
    var start = traced.start(choice(INTS, 700_000), choice(INTS, 700_000));
    assertTrace("equal", traced.trace(start, 2_000));
  }

  @Test
  void onlyOneInputFails() {
    var traced = ints(pair -> pair[0] == 5 && pair[1] == 3);
    assertTrace("only", traced.trace(traced.start(choice(INTS, 5), choice(INTS, 3)), 2_000));
  }

  /** Once `a` and `b` are brought together, `c`, held at or above `a`, shrinks again. */
  @Test
  void aThirdDrawShrinksOnceTwoAreTogether() {
    var traced =
        new Traced(
            List.of(INTS, INTS, INTS),
            values ->
                (Integer) values[1] == (Integer) values[0] + 1
                    && (Integer) values[2] >= (Integer) values[0]);
    var start =
        traced.start(
            choice(INTS, Integer.MAX_VALUE),
            choice(INTS, Integer.MIN_VALUE),
            choice(INTS, Integer.MAX_VALUE));
    assertTrace("third", traced.trace(start, 2_000));
  }

  record Pair(int left, int right) {}

  @Test
  void aRecordsFields() {
    var pairs = domain(INTS, INTS, Pair::new);
    var traced =
        new Traced(
            List.of(pairs),
            values -> {
              var pair = (Pair) values[0];
              return pair.right() == pair.left() + 1;
            });
    var start = traced.start(choice(INTS, Integer.MAX_VALUE), choice(INTS, Integer.MIN_VALUE));
    assertTrace("record", traced.trace(start, 2_000));
  }

  @Test
  void drawsUnderOtherBoundsStayApart() {
    var bounded = integers().atLeast(-1000).atMost(1000);
    var traced =
        new Traced(
            List.of(INTS, bounded), values -> (Integer) values[1] == (Integer) values[0] + 1);
    var start = traced.start(choice(INTS, 500), choice(bounded, 501));
    assertTrace("unlike", traced.trace(start, 2_000));
  }

  /** Lists of one byte each: a draw of several choices, brought together by its last. */
  @Test
  void listsOfOneByte() {
    var bytes = lists(integers().atLeast(0).atMost(255));
    var traced =
        new Traced(
            List.of(bytes, bytes),
            values -> {
              var xs = (List<?>) values[0];
              var ys = (List<?>) values[1];
              return xs.size() == 1
                  && ys.size() == 1
                  && (Integer) ys.get(0) == (Integer) xs.get(0) + 1;
            });
    var start = traced.start(1, 200, 0, 1, 201, 0);
    assertTrace("lists", traced.trace(start, 2_000));
  }

  /** Every budget around where the shared passes stop, and what shrinking ends at within it. */
  @Test
  void theBudgetHolds() {
    var traced = ints(pair -> pair[1] == pair[0] + 1);
    var start = traced.start(choice(INTS, Integer.MAX_VALUE), choice(INTS, Integer.MIN_VALUE));
    int plain = Shrinker.shrink(start, traced.test(), 2_000).runs();
    var said = new StringBuilder();
    for (int budget = plain - 1; budget <= plain + 12; budget++) {
      said.append(budget)
          .append(": ")
          .append(traced.said(Shrinker.shrinkRelated(start, traced.test(), budget)));
    }
    assertTrace("budgets", said.toString());
  }

  /**
   * Draws that must stay one apart, but no lower than 10, going down a step a round: brought
   * together after the round in which 500 runs have gone by, though the passes aren't stuck, at
   * budgets that end before that turn, in it and after it.
   */
  @Test
  void aTurnAfterEach500Runs() {
    var traced = ints(pair -> pair[0] >= 10 && Math.abs(pair[0] - pair[1]) == 1);
    var start = traced.start(choice(INTS, 300), choice(INTS, 299));
    var said = new StringBuilder();
    for (int budget = 490; budget <= 620; budget += 5) {
      said.append(budget)
          .append(": ")
          .append(traced.said(Shrinker.shrinkRelated(start, traced.test(), budget)));
    }
    said.append(traced.said(Shrinker.shrinkRelated(start, traced.test(), 2_000)));
    assertTrace("turns", said.toString());
  }

  /**
   * The first two draws, under unlike bounds, go down a step a round whatever the turns do, and the
   * third gives each turn something to try, so the runs count the turns. A round ends on 500 runs
   * exactly here, and has its turn; the next comes 500 runs after that one ends.
   */
  @Test
  void eachTurnComes500RunsAfterTheLast() {
    var lower = integers().atLeast(0).atMost(1000);
    var higher = integers().atLeast(0).atMost(1001);
    var traced =
        new Traced(
            List.of(lower, higher, lower),
            values ->
                Math.abs((Integer) values[0] - (Integer) values[1]) == 1
                    && (Integer) values[2] >= 16);
    var start = traced.start(choice(lower, 130), choice(higher, 131), choice(lower, 64));
    assertThat(traced.said(Shrinker.shrinkRelated(start, traced.test(), 511)))
        .isEqualTo("ends at [120, 119, 16] after 511 runs, 23 steps\n");
    assertThat(traced.said(Shrinker.shrinkRelated(start, traced.test(), 2_000)))
        .isEqualTo("ends at [86, 87, 16] after 2000 runs, 90 steps\n");
  }

  /** Both lowered together as far as still fails, found by halving between none and all. */
  @Test
  void bothLoweredPartWay() {
    var traced = ints(pair -> pair[1] == pair[0] + 1 && pair[0] >= 1000);
    var start = traced.start(choice(INTS, 5000), choice(INTS, 5001));
    assertTrace("halved", traced.trace(start, 2_000));
  }

  /**
   * From -1 and 0 bringing the two together gets nowhere: the lower, 0, is at its simplest already,
   * and decision 193 never sets the higher to it. Lowering one while the other is raised, by one
   * then by two, does (decision 203).
   */
  @Test
  void theEarlierDrawAtItsSimplest() {
    var traced = ints(pair -> pair[1] == pair[0] + 1);
    assertTrace("simplest", traced.trace(traced.start(choice(INTS, -1), choice(INTS, 0)), 2_000));
  }

  /** Draws of one choice up to 1, where one or two above the simplest is past the bound. */
  @Test
  void twoBooleans() {
    var traced =
        new Traced(
            List.of(booleans(), booleans()), values -> (Boolean) values[0] && !(Boolean) values[1]);
    assertTrace("booleans", traced.trace(traced.start(1, 0), 2_000));
  }

  /** From [1] and [2], lists all 0 are empty, so the element alone is zeroed: [0] and [1]. */
  @Test
  void aListsElementAtItsSimplest() {
    var lists = lists(integers());
    var traced =
        new Traced(
            List.of(lists, lists),
            values -> {
              var xs = (List<?>) values[0];
              var ys = (List<?>) values[1];
              return xs.size() == 1
                  && ys.size() == 1
                  && (Integer) ys.get(0) == (Integer) xs.get(0) + 1;
            });
    assertTrace("list-simplest", traced.trace(traced.start(1, 1, 0, 1, 3, 0), 2_000));
  }

  /** From (4, 4) and (4, 5) all four numbers must drop at once: a record's are, to (0, 0). */
  @Test
  void aRecordAtItsSimplest() {
    var numbers = integers().atLeast(0).atMost(255);
    var pairs = domain(numbers, numbers, Pair::new);
    var traced =
        new Traced(
            List.of(pairs, pairs),
            values -> {
              var one = (Pair) values[0];
              int number = one.right();
              return one.left() == number && values[1].equals(new Pair(number, number + 1));
            });
    assertTrace("record-simplest", traced.trace(traced.start(4, 4, 4, 5), 2_000));
  }

  /** A single list's elements aren't draws to bring together, but are ranked together. */
  @Test
  void aListsElementsAreOnlyRanked() {
    var bytes = lists(integers().atLeast(0).atMost(255));
    var traced =
        new Traced(
            List.of(bytes),
            values -> {
              var xs = (List<?>) values[0];
              return xs.size() == 2 && (Integer) xs.get(1) == (Integer) xs.get(0) + 1;
            });
    assertTrace("elements", traced.trace(traced.start(1, 200, 1, 201, 0), 2_000));
  }

  record Outer(Pair pair, int count) {}

  /**
   * A record's fields are brought together, not the fields of a record inside it: ranking them
   * brings those near enough for the moves past them.
   */
  @Test
  void aRecordInsideARecord() {
    var outers = domain(domain(INTS, INTS, Pair::new), INTS, Outer::new);
    var traced =
        new Traced(
            List.of(outers),
            values -> {
              var pair = ((Outer) values[0]).pair();
              return pair.right() == pair.left() + 1;
            });
    var start =
        traced.start(
            choice(INTS, Integer.MAX_VALUE),
            choice(INTS, Integer.MIN_VALUE),
            choice(INTS, Integer.MAX_VALUE));
    assertTrace("inner", traced.trace(start, 2_000));
  }

  /** Once two draws are brought together, the shared passes shrink a third they held up. */
  @Test
  void theSharedPassesAgain() {
    var longs = longs();
    var traced =
        new Traced(
            List.of(INTS, INTS, longs),
            values ->
                (Integer) values[1] == (Integer) values[0] + 1
                    && (Long) values[2] >= (Integer) values[0]);
    var start =
        traced.start(
            choice(INTS, Integer.MAX_VALUE),
            choice(INTS, Integer.MIN_VALUE),
            choice(longs, (long) Integer.MAX_VALUE));
    assertTrace("again", traced.trace(start, 2_000));
  }

  /** A candidate that fails without saying what it drew is never kept. */
  @Test
  void aFailureThatDrewNothingKnown() {
    var traced = ints(pair -> pair[1] == pair[0] + 1);
    var start = traced.start(choice(INTS, Integer.MAX_VALUE), choice(INTS, Integer.MIN_VALUE));
    var blind = Shrinker.Test.seeing(candidate -> new Shrinker.Ran(null, true));
    var result = Shrinker.shrinkRelated(start, blind, 2_000);
    assertTrace("blind", traced.said(result));
  }

  /** One less than a positive draw: the least pair has the later draw at its simplest. */
  @Test
  void theLaterDrawAtItsSimplest() {
    var traced = ints(pair -> pair[0] > 0 && pair[1] == pair[0] - 1);
    var start = traced.start(choice(INTS, Integer.MAX_VALUE), choice(INTS, Integer.MAX_VALUE - 1));
    assertTrace("later-simplest", traced.trace(start, 2_000));
  }

  /**
   * From 2 and 3 neither raising nor lowering both reaches 0 and 1, as a number's choices step
   * between its signs: the lower set to its simplest, and the higher just above it, does.
   */
  @Test
  void theLowerAtItsSimplest() {
    var traced = ints(pair -> pair[1] == pair[0] + 1);
    assertTrace(
        "lower-simplest", traced.trace(traced.start(choice(INTS, 2), choice(INTS, 3)), 2_000));
  }

  /**
   * The last two draws brought together from their simplest, the round goes again, and the first is
   * then brought to the second: what's kept counts as progress.
   */
  @Test
  void anotherRoundAfterTheLowerAtItsSimplest() {
    var traced =
        new Traced(
            List.of(INTS, INTS, INTS),
            values -> {
              int first = (Integer) values[0];
              int second = (Integer) values[1];
              return (Integer) values[2] == second + 1 && first >= second;
            });
    var start = traced.start(choice(INTS, 1), choice(INTS, 1), choice(INTS, 2));
    assertTrace("another-round", traced.trace(start, 2_000));
  }

  /** The same where a list's element alone is what was set to its simplest. */
  @Test
  void anotherRoundAfterAListsElementAtItsSimplest() {
    var lists = lists(integers());
    var traced =
        new Traced(
            List.of(lists, lists, lists),
            values -> {
              var all = Arrays.stream(values).map(value -> (List<?>) value).toList();
              if (all.stream().anyMatch(list -> list.size() != 1)) {
                return false;
              }
              int first = (Integer) all.get(0).get(0);
              int second = (Integer) all.get(1).get(0);
              return (Integer) all.get(2).get(0) == second + 1 && first >= second;
            });
    var start = traced.start(1, 1, 0, 1, 1, 0, 1, 3, 0);
    assertTrace("list-another-round", traced.trace(start, 2_000));
  }
}
