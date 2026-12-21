package io.proptastic;

import static io.proptastic.Proptastic.*;
import static io.proptastic.Traces.assertTrace;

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
 * one or two above; both lowered together, by twos then by ones; either set to its simplest and the
 * other at it or just above; and the shared passes again from whatever it kept.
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
}
