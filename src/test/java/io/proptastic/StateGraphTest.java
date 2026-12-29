package io.proptastic;

import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.StateGraph.Way;
import io.proptastic.core.Choices;
import io.proptastic.core.TypedChoices;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/** What a search over every state keeps of what its runs found, and how it follows one. */
class StateGraphTest {
  private static final TypedChoices STEP = step(0);

  /** A step of one choice in 0 to 2. */
  private static TypedChoices step(long value) {
    return TypedChoices.of(new long[] {value}, new long[] {2});
  }

  /** A step drew {@code value}, and led to {@code to}: whether the run goes on. */
  private static boolean on(StateGraph graph, long value, int to, boolean marked) {
    var source = new Source(Choices.replay(step(value)));
    source.choice(2);
    var place =
        new StateGraph.Place() {
          @Override
          public int ending() {
            return to;
          }

          @Override
          public int passing() {
            return to;
          }
        };
    return graph.stepped(source, 0, () -> marked, place) != null;
  }

  private static boolean on(StateGraph graph, long value, int to) {
    return on(graph, value, to, false);
  }

  private static StateGraph following(int most) {
    var graph = new StateGraph(most);
    graph.follow(0, 0, true);
    return graph;
  }

  @Test
  void aWalkGoesOnUntilItMarksALabelOrTheRunsAreSpent() {
    assertThat(on(following(9), 0, 1, false)).isTrue();
    assertThat(on(following(9), 0, 1, true)).isFalse();
    assertThat(on(following(1), 0, 1, false)).isFalse();
  }

  @Test
  void aWalkTakesAsManyStepsAsARunMay() {
    var graph = following(99);
    for (int step = 1; step < Steps.LONGEST; step++) {
      assertThat(on(graph, 0, step)).isTrue();
    }
    assertThat(on(graph, 0, Steps.LONGEST)).isFalse();
  }

  @Test
  void aWalkGoesOnForASecond() {
    var now = new long[] {-5};
    var graph = new StateGraph(9, () -> now[0]);
    graph.follow(0, 0, true);
    now[0] += TimeUnit.SECONDS.toNanos(1);
    assertThat(on(graph, 0, 1)).isTrue();
    now[0]++;
    assertThat(on(graph, 0, 2)).isFalse();
  }

  /**
   * Whether a run sent to state 1, {@code lead} steps in, arrived, having been at each state of
   * {@code passing} in turn.
   */
  private static boolean arrived(int lead, int... passing) {
    var graph = new StateGraph(9);
    graph.took(0, STEP, 1);
    graph.follow(1, lead, true);
    for (int state : passing) {
      on(graph, 0, state);
    }
    return java.util.Objects.requireNonNull(graph.ended(STEP)).arrived();
  }

  @Test
  void aRunArrivesWhereItsLeadEndsAtTheStateItWasSentTo() {
    assertThat(arrived(2, 0, 1)).isTrue();
    assertThat(arrived(2, 1, 0)).isFalse();
    // it ended before its lead did
    assertThat(arrived(2, 1)).isFalse();
    assertThat(arrived(2)).isFalse();
  }

  @Test
  void aDiscardedDrawIsAWayThatGoesNowhereWhereTheRunHadArrived() {
    var graph = following(9);
    on(graph, 0, 1);
    var drawn = TypedChoices.of(new long[] {0, 1, 2}, new long[] {2, 1, 2});
    assertThat(graph.ended(drawn)).isEqualTo(new StateGraph.Walked(true, 2));
    assertThat(graph.leads(1, 0)).isEqualTo(StateGraph.NOWHERE);
    assertThat(graph.choices(graph.step(new Way(1, 0)))).isEqualTo(step(2));
    // on its way there, or told to stop, it took none
    graph.follow(1, 2, true);
    on(graph, 0, 0);
    assertThat(graph.ended(drawn)).isEqualTo(new StateGraph.Walked(false, 0));
    graph.follow(1, 0, false);
    assertThat(graph.ended(drawn)).isEqualTo(new StateGraph.Walked(true, 0));
    assertThat(graph.ended(drawn)).isNull();
    assertThat(graph.ways(1)).isEqualTo(1);
  }

  @Test
  void aWalkStopsAtAStateLeftForAShorterRun() {
    var graph = following(9);
    on(graph, 0, 1);
    assertThat(graph.failed()).isEqualTo(1);
    graph.follow(0, 0, true);
    assertThat(on(graph, 1, 1)).isFalse();
    assertThat(graph.ended(STEP)).isEqualTo(new StateGraph.Walked(true, 1));
    // taken by a run straight to it, it's as any other
    graph.took(1, STEP, 0);
    graph.follow(0, 0, true);
    assertThat(on(graph, 2, 1)).isTrue();
  }

  @Test
  void aRunThatFailedOnItsFirstWayTookNone() {
    var graph = following(9);
    assertThat(graph.failed()).isZero();
    assertThat(graph.failed()).isZero();
  }

  @Test
  void aStepThatDrawsNothingIsAWayToo() {
    var graph = new StateGraph(9);
    graph.took(0, TypedChoices.empty(), 0);
    assertThat(graph.steps(0)).containsExactly(1);
    assertThat(graph.asks(0)).isNull();
  }

  @Test
  void statesThatGoOnAlikeShareTheirSteps() {
    var graph = new StateGraph(99);
    for (int state = 0; state < 3; state++) {
      for (int value = 0; value < 3; value++) {
        graph.took(state, step(value), state + 1);
      }
    }
    assertThat(graph.steps(2)).containsExactly(1, 2, 3).isEqualTo(graph.steps(0));
    // others after the same step are found again too
    graph.took(3, step(1), 4);
    graph.took(4, step(1), 5);
    graph.took(5, step(2), 0);
    assertThat(graph.steps(3)).containsExactly(4).isEqualTo(graph.steps(4));
    assertThat(graph.steps(5)).containsExactly(5);
    assertThat(graph.choices(graph.step(new Way(1, 1)))).isEqualTo(step(1));
    assertThat(graph.taken(new Way(1, 2))).isTrue();
    assertThat(graph.taken(new Way(1, 3))).isFalse();
    assertThat(graph.asks(1)).isNull();
    assertThat(graph.asks(3)).containsExactly(2);
  }

  @Test
  void aStatesWaysAreMovedOnlyWhenTheyOutgrowTheirRoom() {
    var ways = new StateGraph.Ways();
    ways.add(1);
    var room = ways.to;
    ways.add(2);
    assertThat(ways.to).isSameAs(room).startsWith(1, 2).hasSize(4);
    for (int place = 3; place < 6; place++) {
      ways.add(place);
    }
    assertThat(ways.to).startsWith(1, 2, 3, 4, 5).hasSize(6);
  }

  @Test
  void theRunThatTookAWayIsTheOneSentAndTheWaysBeforeIt() {
    var graph = following(9);
    on(graph, 0, 1);
    on(graph, 0, 0);
    on(graph, 1, 1);
    assertThat(graph.failed()).isEqualTo(3);
    // the way it failed on is taken by a run straight to it
    graph.took(0, step(2), 1);
    graph.took(1, step(1), 1);
    assertThat(before(graph, 0, 1))
        .isEqualTo(new StateGraph.Before(0, List.of(new Way(0, 0), new Way(1, 0))));
    assertThat(before(graph, 0, 2)).isEqualTo(new StateGraph.Before(0, List.of()));
    assertThat(before(graph, 1, 1)).isEqualTo(new StateGraph.Before(1, List.of()));
    // no run took it
    assertThat(before(graph, 1, 2)).isEqualTo(new StateGraph.Before(1, List.of()));
  }

  private static StateGraph.Before before(StateGraph graph, int state, int way) {
    return graph.before(List.of(0, 1).iterator(), new Way(state, way));
  }
}
