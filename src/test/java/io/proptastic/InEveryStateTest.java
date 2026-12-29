package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.Choices;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Show;
import io.proptastic.core.Step;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/** {@code .inEveryState(…)}: every state a small model reaches (decision 223). */
class InEveryStateTest {
  /** A state of one number and one flag. */
  static final class Cell {
    int number;
    boolean flag;
  }

  /** Switches numbered from 0, each set on or off. */
  private static Steps<Cell> switches(int count) {
    return steps(Cell::new)
        .step(
            "set",
            integers().atLeast(0).atMost(count - 1),
            booleans(),
            (cell, at, on) -> {
              cell.number = on ? cell.number | 1 << at : cell.number & ~(1 << at);
            });
  }

  private static <S> Function<S, Object> of(Function<S, Object> state) {
    return state;
  }

  /** Every run a search of {@code steps}, of at most {@code most} runs, asks for, made. */
  private static <S> StateSearch searched(Steps<S> steps, Function<S, Object> state, int most)
      throws Throwable {
    var script = steps.script();
    var places =
        new Places<S>(state, script.records(), most, Exhaustive.MOST, new Script.After<S>() {});
    var search = new StateSearch(places, Show.anywhere(), most);
    var runs = script.runs();
    while (!search.done()) {
      var choices = Choices.replay(search.next());
      try {
        script.play(new Source(choices).draw(runs), places);
      } catch (Source.Rejected rejected) {
        // a way that goes nowhere: it never ended
      }
      search.went(choices.drawn());
    }
    return search;
  }

  private static <S> String stopped(Steps<S> steps, Function<S, Object> state, int most) {
    var stopped = assertThrows(StateSearch.Stopped.class, () -> searched(steps, state, most));
    return stopped.message("p", 100);
  }

  @Test
  void aPassSaysHowManyStatesItVisitedAndHowFarIn() throws Throwable {
    assertThat(searched(switches(3), cell -> cell.number, Exhaustive.MOST).passed("p"))
        .isEqualTo("p passed in every state: 8, the furthest 3 steps in");
    var still = steps(Cell::new).step("look", cell -> {});
    assertThat(searched(still, cell -> cell.number, Exhaustive.MOST).passed("p"))
        .isEqualTo("p passed in every state: 1, the furthest 0 steps in");
  }

  @Test
  void theFirstFailureTakesTheFewestStepsThereAre() {
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(switches(4).invariant("not all on", cell -> cell.number != 0b1111))
                    .inEveryState(cell -> cell.number)
                    .check());
    assertThat(failure).hasMessageStartingWith("invariant \"not all on\" broke after step 4: set(");
  }

  @Test
  void aPassDrawsNothingAtRandomAndCountsItsRuns() {
    var starts = new int[1];
    forAll(
            steps(
                    () -> {
                      starts[0]++;
                      return new Cell();
                    })
                .step("set", booleans(), (cell, on) -> cell.flag = on))
        .inEveryState(cell -> cell.flag)
        .allow("nondeterministic", "counts its runs")
        .check();
    // two runs of no steps; two ways on from each of two states; then two from each of the three
    // other runs that reached one
    assertThat(starts[0]).isEqualTo(2 + 2 * 2 + 3 * 2);
  }

  @Test
  void omnistatewiseIsTheSame() {
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(switches(2).invariant("not both on", cell -> cell.number != 0b11))
                    .omnistatewise(cell -> cell.number)
                    .check());
    assertThat(failure).hasMessageContaining("broke after step 2: set(");
  }

  @Test
  void aModelWithNoEndFailsAndSaysHowFarItGot() {
    var adds =
        steps(Cell::new)
            .step("add", integers().atLeast(0).atMost(9), (cell, by) -> cell.number += by);
    assertThat(stopped(adds, cell -> cell.number, 200))
        .isEqualTo(
            """
            p failed: 200 runs didn't reach every state
              states so far: 28
               the furthest: 3 steps in
              ! bound what the steps draw or how far the state can go, leave out of .inEveryState(…) \
            what no step depends on, allow more with .limit(…), or take it off to sample runs\
            """);
    var slow = steps(Cell::new).step("add", cell -> cell.number++);
    assertThat(stopped(slow, cell -> cell.number, Exhaustive.MOST))
        .startsWith(
            """
            p failed: the 50 steps a run may take didn't reach every state
              states so far: 51
            """);
    assertThatThrownBy(() -> forAll(slow).inEveryState(cell -> cell.number).check())
        .isInstanceOf(IllegalStateException.class)
        .hasMessageStartingWith("aModelWithNoEndFailsAndSaysHowFarItGot failed: the 50 steps");
  }

  @Test
  void justAsManyRunsAsItMayMakeIsEnough() throws Throwable {
    int runs = 2 + 4 * 4;
    assertThat(searched(switches(2), cell -> cell.number, runs).done()).isTrue();
    assertThat(stopped(switches(2), cell -> cell.number, runs - 1)).contains("didn't reach every");
  }

  @Test
  void aSearchMakesAsManyRunsAsItsGiven() {
    // two runs of no steps, and four ways on from each of four states
    forAll(switches(2)).inEveryState(cell -> cell.number).limit(18).check();
    var stops = forAll(switches(2)).inEveryState(cell -> cell.number).limit(17);
    assertThatThrownBy(stops::check)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("failed: 17 runs didn't reach every state")
        .hasMessageContaining("allow more with .limit(…)");
  }

  @Test
  void theMostRunsItMakesAreThoseThatVisitAndUpToAHundredThousandThatCompare() {
    assertThat(StateSearch.limit(17)).isEqualTo(34);
    assertThat(StateSearch.limit(100_000)).isEqualTo(200_000);
    assertThat(StateSearch.limit(1_000_000)).isEqualTo(1_100_000);
    assertThat(StateSearch.limit(Integer.MAX_VALUE)).isEqualTo(Integer.MAX_VALUE + 100_000L);
  }

  /** Ten times the limit is past an int, and a draw is discarded. */
  @Test
  void aLimitOfAsManyRunsAsThereCanBeStillAllowsADiscardedDraw() {
    var even =
        steps(Cell::new)
            .step(
                "set",
                integers().atLeast(0).atMost(3),
                (cell, number) -> {
                  assume(number % 2 == 0);
                  cell.number = number;
                });
    forAll(even).inEveryState(cell -> cell.number).limit(Integer.MAX_VALUE).check();
    forAll(even).inEveryState(cell -> cell.number).limit(300_000_000).check();
  }

  @Test
  void aLimitNeedsEveryStateAndARun() {
    var alone = forAll(switches(2)).limit(9);
    assertThatThrownBy(alone::check)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageStartingWith(".limit(…) is how many runs .inEveryState(…) may take");
    assertThatThrownBy(() -> alone.threads(2))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageStartingWith(".limit(…)");
    assertThatThrownBy(() -> alone.limit(0))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(".limit(n) takes at least 1 run: 0");
    assertThat(alone.limit(1)).isSameAs(alone);
  }

  @Test
  void aStateThatLeavesOutWhatTheNextStepDependsOnFails() {
    // the lamp blows on its third press, which its light doesn't show
    var lamp =
        steps(Cell::new)
            .step(
                "press",
                cell -> {
                  cell.number = Math.min(3, cell.number + 1);
                  cell.flag = !cell.flag && cell.number < 3;
                });
    assertThat(stopped(lamp, cell -> cell.flag, Exhaustive.MOST))
        .isEqualTo(
            """
            p failed: two runs reach one state, then go on differently
                state: false
              one run: no steps, then press() → true
              another: press(), press(), then press() → false
              ! the next step depends on something .inEveryState(…) leaves out: add it\
            """);
  }

  @Test
  void aStepOneRunSkipsOrHasntIsToldApart() {
    // opening shows nothing, and passing needs it
    var skips =
        steps(Cell::new)
            .step("open", cell -> cell.flag = true)
            .step("pass", cell -> cell.number = 1)
            .when(cell -> cell.flag);
    assertThat(stopped(skips, cell -> cell.number, Exhaustive.MOST))
        .contains("  one run: no steps, then skips that step\n")
        .contains("  another: open(), then pass() → 1\n");
    var more =
        steps(Cell::new)
            .step("open", cell -> cell.flag = true)
            .step(
                "pick",
                fromState((Cell cell) -> integers().atLeast(0).atMost(cell.flag ? 1 : 0)),
                (cell, one) -> {});
    assertThat(stopped(more, cell -> cell.number, Exhaustive.MOST))
        .contains("  one run: no steps, then has no such step to take\n")
        .contains("  another: open(), then pick(1) → 0\n");
    var fewer =
        steps(Cell::new)
            .step("open", cell -> cell.flag = true)
            .step(
                "pick",
                fromState((Cell cell) -> integers().atLeast(0).atMost(cell.flag ? 0 : 1)),
                (cell, one) -> {});
    assertThat(stopped(fewer, cell -> cell.number, Exhaustive.MOST))
        .contains("  one run: no steps, then pick(1) → 0\n")
        .contains("  another: open(), then has no such step to take\n");
  }

  @Test
  void aFailureOnlyAnotherRunToAStateReachesIsFound() {
    // a third put breaks it, though how many there were isn't in the state
    var puts =
        steps(Cell::new)
            .step("put", cell -> cell.number++)
            .invariant("holds two", cell -> cell.number < 3);
    assertThatThrownBy(() -> forAll(puts).inEveryState(cell -> cell.number > 0).check())
        .isInstanceOf(PropertyFailure.class)
        .hasMessageContaining("broke after step 3: put()");
  }

  @Test
  void aStateWithNoEqualsFailsAtOnce() {
    var still = steps(Cell::new).step("look", cell -> {});
    assertThat(stopped(still, cell -> cell, Exhaustive.MOST))
        .startsWith("p failed: its state at the start isn't equal to itself\n  one run: ")
        .endsWith("as a value with equals, such as a record, and start each run the same");
  }

  @Test
  void aStateMayBeNull() throws Throwable {
    var once = steps(Cell::new).step("set", cell -> cell.flag = true);
    assertThat(searched(once, cell -> cell.flag ? "set" : null, Exhaustive.MOST).passed("p"))
        .isEqualTo("p passed in every state: 2, the furthest 1 step in");
    var lost = steps(Cell::new).step("add", cell -> cell.number++);
    assertThat(stopped(lost, cell -> cell.number > 1 ? "two" : null, Exhaustive.MOST))
        .contains("    state: null\n");
  }

  @Test
  void aDiscardedDrawIsAWayThatGoesNowhere() throws Throwable {
    var odd =
        steps(Cell::new)
            .step(
                "set",
                integers()
                    .atLeast(0)
                    .atMost(3)
                    .map(number -> {
                      assume(number % 2 == 1);
                      return number;
                    }),
                (cell, number) -> cell.number = number);
    assertThat(searched(odd, cell -> cell.number, Exhaustive.MOST).passed("p"))
        .isEqualTo("p passed in every state: 3, the furthest 1 step in");
  }

  @Test
  void theOtherRunsAreComparedUpToALimit() throws Throwable {
    // 8 states by 6 ways are 48 runs, 41 of them to a state seen before; 60 more compare ten
    assertThat(searched(switches(3), cell -> cell.number, 60).passed("p"))
        .isEqualTo(
            "p passed in every state: 8, the furthest 3 steps in · 10 of 41 other runs to them"
                + " compared");
  }

  /** One state whose own runs would take every run left can't hide what another's would show. */
  @Test
  void eachStatesFirstOtherRunIsComparedBeforeAnySecond() {
    var hides =
        steps(Cell::new)
            .step("look", integers().atLeast(0).atMost(9), (cell, at) -> {})
            .step(
                "set",
                booleans(),
                (cell, on) -> {
                  cell.number = 1;
                  cell.flag = on;
                })
            .step("fire", cell -> cell.number = cell.flag ? 2 : cell.number);
    // two states by 13 ways, after two runs of no steps
    assertThat(stopped(hides, cell -> cell.number, 2 + 2 * 13))
        .contains("two runs reach one state")
        .contains("then fire() → 2");
  }

  @Test
  void itsRunsAreCountedAsItComesToAState() {
    var slow = steps(Cell::new).step("add", cell -> cell.number++);
    assertThat(stopped(slow, cell -> cell.number, 10))
        .startsWith("p failed: 10 runs didn't reach every state\n  states so far: 9\n");
  }

  /** A run of 50 steps to a state seen before can't go a step on, so there's nothing to compare. */
  @Test
  void theLongestRunIsTakenWholeAndNeverComparedFurther() throws Throwable {
    var stops =
        steps(Cell::new)
            .step("add", booleans(), (cell, on) -> cell.number = Math.min(49, cell.number + 1));
    assertThat(searched(stops, cell -> cell.number, Exhaustive.MOST).passed("p"))
        .isEqualTo("p passed in every state: 50, the furthest 49 steps in");
    var goesOn =
        steps(Cell::new)
            .step(
                "add",
                booleans(),
                (cell, on) -> cell.number = on ? cell.number + 1 : Math.min(49, cell.number + 1));
    assertThat(stopped(goesOn, cell -> cell.number, Exhaustive.MOST))
        .startsWith("p failed: the 50 steps a run may take didn't reach every state");
  }

  @Test
  void waysWithOtherValuesAreOtherWaysThoughTheyEndAlike() {
    var draws =
        steps(Cell::new)
            .step("open", cell -> cell.flag = true)
            .step(
                "pick",
                fromState((Cell cell) ->
                    integers()
                        .atLeast(0)
                        .atMost(1)
                        .flatMap(
                            one -> integers().atLeast(0).atMost((one == 1) == cell.flag ? 1 : 0))),
                (cell, one) -> {});
    assertThat(stopped(draws, cell -> cell.number, Exhaustive.MOST))
        .contains("two runs reach one state, then go on differently");
  }

  @Test
  void whatADiscardedDrawGoesOnToIsSaid() {
    var picky =
        steps(Cell::new)
            .step("open", cell -> cell.flag = true)
            .step(
                "set",
                fromState((Cell cell) ->
                    integers()
                        .atLeast(0)
                        .atMost(0)
                        .map(number -> {
                          assume(!cell.flag);
                          return number;
                        })),
                (cell, number) -> {});
    assertThat(stopped(picky, cell -> cell.number, Exhaustive.MOST))
        .contains("  another: open(), then a step whose draw is discarded\n");
  }

  /** What watches the steps too, as a spec they follow, is told what the search is. */
  @Test
  void whatElseWatchesTheStepsIsToldOfThem() {
    var told = new ArrayList<String>();
    var places =
        new Places<Integer>(
            state -> state,
            true,
            1,
            1,
            new Script.After<>() {
              @Override
              public void start(Integer state) {
                told.add("start " + state);
              }

              @Override
              public void step(Integer state, List<Step> taken) {
                told.add("step " + state + " after " + taken.size());
              }

              @Override
              public void end() {
                told.add("end");
              }
            });
    places.start(3);
    places.step(3, List.of());
    places.end();
    assertThat(told).containsExactly("start 3", "step 3 after 0", "end");
  }

  @Test
  void aBudgetThatRunsOutSaysHowManyStatesItVisited() throws Throwable {
    var search = searched(switches(2), cell -> cell.number, Exhaustive.MOST);
    assertThat(search.ranOut("p", "2s"))
        .isEqualTo(
            "proptastic: p passed in 4 states so far, before its budget of 2s ran out"
                + System.lineSeparator());
    var unrun =
        new StateSearch(
            new Places<Cell>(cell -> cell, true, 1, 1, new Script.After<>() {}),
            Show.anywhere(),
            1);
    assertThat(unrun.ranOut("p", "2s")).startsWith("proptastic: p passed in 1 state so far,");
  }

  @Test
  void itDoesntGoWithThreadsOrAmbient() {
    var property = forAll(switches(2)).inEveryState(cell -> cell.number);
    assertThatThrownBy(() -> property.threads(2))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("one step at a time");
    assertThatThrownBy(property.ambient()::check)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining(".ambient()");
  }

  /** The guides' desk: a reservation held while an order is out, a fill as late as two ticks. */
  static final class Desk {
    int position = 70;
    int closed;
    final Map<String, Integer> leases = new TreeMap<>();
    final Map<String, Integer> out = new TreeMap<>();
    final boolean waits;

    Desk(boolean waits) {
      this.waits = waits;
    }

    void reserve(String order) {
      if (closed == 0 && !out.containsKey(order) && position + 15 * leases.size() + 15 <= 100) {
        leases.put(order, 3);
        out.put(order, 2);
      }
    }

    void execute(String order) {
      if (out.remove(order) != null) {
        leases.remove(order);
        position += 15;
      }
    }

    void tick() {
      closed = Math.max(0, closed - 1);
      for (var ticking : List.of(leases, out)) {
        ticking.replaceAll((order, left) -> left - 1);
        ticking.values().removeIf(left -> left == 0);
      }
    }

    void reopen() {
      leases.clear();
      closed = waits ? 3 : 0;
    }

    List<Object> whole() {
      return List.of(position, Map.copyOf(leases), Map.copyOf(out), closed);
    }
  }

  private static Steps<Desk> desk(boolean waits) {
    var orders = elements("A", "B", "C");
    return steps(() -> new Desk(waits))
        .step("reserve", orders, Desk::reserve)
        .step("execute", orders, Desk::execute)
        .step("tick", Desk::tick)
        .step("reopen", Desk::reopen)
        .invariant("within the limit", desk -> desk.position <= 100);
  }

  @Test
  void theDeskKeepsItsLimitInEveryStateAndItsReopeningBugIsFound() throws Throwable {
    assertThat(searched(desk(true), Desk::whole, Exhaustive.MOST).passed("p"))
        .isEqualTo("p passed in every state: 90, the furthest 7 steps in");
    assertThatThrownBy(() -> forAll(desk(false)).inEveryState(Desk::whole).check())
        .hasMessageStartingWith("invariant \"within the limit\" broke after step 7: execute(");
    Function<Desk, Object> without =
        of(desk -> List.of(desk.position, new ArrayList<>(desk.leases.entrySet()), desk.closed));
    assertThat(stopped(desk(true), without, Exhaustive.MOST))
        .contains("two runs reach one state, then go on differently");
  }
}
