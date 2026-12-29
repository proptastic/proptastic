package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.proptastic.core.Choices;
import io.proptastic.core.Events;
import io.proptastic.core.Settings;
import io.proptastic.core.Show;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SplittableRandom;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntPredicate;
import java.util.function.IntUnaryOperator;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Runs of {@code .inEveryState(…)} that walk on, which past 100,000 runs find what runs from the
 * start do (decision 225).
 */
class WalkingOnTest {
  private static final int NEVER = Integer.MAX_VALUE;

  @TempDir Path dir;

  @BeforeEach
  void quietly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.DIR, dir.toString());
    System.setProperty(Settings.CORPUS, dir.resolve("corpus").toString());
    System.setProperty(Events.SETTING, "true");
  }

  @AfterEach
  void asBefore() {
    for (var key :
        List.of(Settings.REPLAY, Settings.DIR, Settings.CORPUS, Settings.RECORD, Events.SETTING)) {
      System.clearProperty(key);
    }
  }

  /**
   * How a search ended: what a pass or a stop says, or what a run failed with; whether it passed;
   * and its runs, each way a walk took counted as one.
   */
  private record Found(String said, boolean passed, int tries) {}

  /** A search's run: what it drew, whether it was discarded, and what it failed with. */
  private record Made(Choices choices, boolean discarded, String failure) {}

  /**
   * A search of some steps' states, at most {@code most} runs to visit them, walking on after
   * {@code after} of those; {@code may} says whether a run may, by how many came before it.
   */
  private record Limits(int most, int after, IntPredicate may) {
    static Limits after(int after) {
      return new Limits(Exhaustive.MOST, after, run -> true);
    }

    Limits most(int most) {
      return new Limits(most, after, may);
    }
  }

  /** A search and its runs, each made as a property's run makes it. */
  private static final class Searched<S> {
    final Script<S> script;
    final Places<S> places;
    final StateSearch search;
    final IntPredicate may;

    /** Whether each run made was followed. */
    final List<Boolean> followed = new ArrayList<>();

    Searched(Steps<S> steps, Function<S, Object> state, Limits limits) {
      script = steps.script();
      places =
          new Places<>(
              state, script.records(), limits.most(), limits.after(), new Script.After<>() {});
      search = new StateSearch(places, Show.anywhere(), limits.most());
      may = limits.may();
    }

    Made made() {
      var next = search.next();
      followed.add(search.follows(may.test(followed.size())));
      var choices =
          followed.get(followed.size() - 1) ? Choices.followed(next) : Choices.replay(next);
      try {
        script.play(new Source(choices).draw(script.runs()), places);
        return new Made(choices, false, "");
      } catch (Source.Rejected rejected) {
        return new Made(choices, true, "");
      } catch (Throwable failure) {
        return new Made(choices, false, Objects.toString(failure.getMessage()));
      }
    }

    Found found() {
      int tries = 0;
      try {
        while (!search.done()) {
          boolean breaking = search.breaking();
          var made = made();
          var drawn = made.choices().drawn();
          if (made.failure().isEmpty() && !breaking) {
            tries += made.discarded() ? 0 : 1;
            tries += search.went(drawn);
            continue;
          }
          int ways = breaking ? 0 : search.failed(drawn);
          if (ways == 0) {
            return new Found(made.failure() + " on " + drawn.text(), false, tries);
          }
          tries += ways;
        }
      } catch (StateSearch.Stopped stopped) {
        return new Found(stopped.message("p", 100), false, tries);
      }
      return new Found(search.passed("p"), true, tries);
    }
  }

  private static <S> Found found(Steps<S> steps, Function<S, Object> state, Limits limits) {
    return new Searched<>(steps, state, limits).found();
  }

  private static <S> Found found(Steps<S> steps, Function<S, Object> state, int after) {
    return found(steps, state, Limits.after(after));
  }

  /** A generated model's state: where it is, and how many steps it's taken, which its key hides. */
  private static final class At {
    int place;
    int steps;
  }

  private static final int SKIPS = -1;
  private static final int BREAKS = -2;
  private static final int THROWS = -3;

  /** Where each way leads from each of {@code states} places, or what it does instead. */
  private static int[][] table(SplittableRandom random, int states, int ways) {
    var to = new int[states][ways];
    for (int from = 0; from < states; from++) {
      for (int way = 0; way < ways; way++) {
        int pick = random.nextInt(24);
        to[from][way] = pick < 3 ? SKIPS : pick < 10 ? (from + 1) % states : random.nextInt(states);
      }
    }
    for (int broken = random.nextInt(4); broken > 1; broken--) {
      to[random.nextInt(states)][random.nextInt(ways)] = random.nextBoolean() ? BREAKS : THROWS;
    }
    return to;
  }

  /**
   * What a generated model's steps do: after {@code trips} steps, where not 0, it goes back to 0.
   */
  // Never compared or hashed.
  @SuppressWarnings("ArrayRecordComponent")
  private record Table(int[][] to, int trips) {
    void take(At at, int way) {
      int next = to[at.place][way];
      assume(next != SKIPS);
      if (next == THROWS) {
        throw new IllegalStateException("boom");
      }
      at.steps++;
      at.place = next >= 0 && trips > 0 && at.steps % trips == 0 ? 0 : next;
    }

    /**
     * Where a shown run was, {@code one(0), two(3), then one(2) → 7}, and where its last step led,
     * or -1 where it took none.
     */
    int[] goes(String run) {
      var at = new At();
      var parts = run.split(", then ", 2);
      if (!parts[0].equals("no steps")) {
        Stream.of(parts[0].split(", ", -1)).forEach(step -> take(at, way(step)));
      }
      int before = at.place;
      if (!parts[1].contains(" → ")) {
        return new int[] {before, -1};
      }
      take(at, way(parts[1]));
      return new int[] {before, at.place};
    }

    private int way(String step) {
      int way = Integer.parseInt(step.substring(4, step.indexOf(')')));
      return step.startsWith("one") ? way : to[0].length / 2 + way;
    }
  }

  private static Steps<At> generated(long seed, boolean hidden) {
    return generated(seed, hidden, table -> {});
  }

  /**
   * The model {@code seed} generates, what its steps do told to {@code told}: steps drawn ahead or
   * from the state, some discarded, some not allowed; {@code hidden} where its key leaves out what
   * a step depends on.
   */
  private static Steps<At> generated(long seed, boolean hidden, Consumer<Table> told) {
    var random = new SplittableRandom(seed);
    int states = 1 + random.nextInt(40);
    int most = random.nextInt(6);
    int kind = random.nextInt(4);
    int gated = random.nextInt(states);
    var to = table(random, states, 2 * most + 2);
    int trips = 2 + random.nextInt(6);
    var table = new Table(to, hidden ? trips : 0);
    told.accept(table);
    BiConsumer<At, Integer> act = table::take;
    var args = integers().atLeast(0).atMost(most);
    var start = steps(At::new);
    var one =
        switch (kind) {
          case 0 -> start.step("one", args, act::accept);
          case 1 ->
              start.step(
                  "one",
                  args.map(way -> {
                    assume(way != 1);
                    return way;
                  }),
                  act::accept);
          case 2 ->
              start.step(
                  "one",
                  fromState((At at) -> integers().atLeast(0).atMost(at.place % (most + 1))),
                  act::accept);
          default -> start.step("one", args, act::accept).when(at -> at.place != gated);
        };
    return one.step("two", args, (at, way) -> act.accept(at, most + 1 + way))
        .invariant("whole", at -> at.place >= 0);
  }

  @Test
  void walkingEndsAsRunsFromTheStartDoOnGeneratedModels() {
    for (long seed = 0; seed < 300; seed++) {
      var fromTheStart = found(generated(seed, false), at -> at.place, NEVER);
      for (int after : List.of(0, 30)) {
        var walked = found(generated(seed, false), at -> at.place, after);
        assertThat(walked.said()).as("model %d", seed).isEqualTo(fromTheStart.said());
        if (walked.passed()) {
          assertThat(walked.tries()).as("model %d", seed).isEqualTo(fromTheStart.tries());
        }
      }
    }
  }

  @Test
  void walkingNeverPassesAModelWhoseHiddenStateRunsFromTheStartFind() {
    int toldApart = 0;
    for (long seed = 0; seed < 300; seed++) {
      var fromTheStart = found(generated(seed, true), at -> at.place, NEVER);
      for (int after : List.of(0, 30)) {
        var walked = found(generated(seed, true), at -> at.place, after);
        assertThat(walked.passed() && !fromTheStart.passed()).as("model %d", seed).isFalse();
        if (walked.said().contains("then go on differently")) {
          doAsTheySay(walked.said(), seed);
          toldApart++;
        }
      }
    }
    assertThat(toldApart).isGreaterThan(100);
  }

  /** The two runs shown differ, and both do as they're said to on the model {@code seed} makes. */
  private static void doAsTheySay(String said, long seed) {
    // each is on its key's line, or on those after it
    var parts = said.replaceAll("\\s+", " ").split(" state: | one run: | another: | ! ", -1);
    assertThat(parts[2]).as(said).isNotEqualTo(parts[3]);
    var tables = new ArrayList<Table>();
    generated(seed, true, tables::add);
    for (var run : List.of(parts[2], parts[3])) {
      int led = run.contains(" → ") ? Integer.parseInt(run.substring(run.indexOf('→') + 2)) : -1;
      assertThat(tables.get(0).goes(run)).as(said).containsExactly(Integer.parseInt(parts[1]), led);
    }
  }

  @Test
  void theRunShownIsTheShortestWhereThatGoesOnSo() {
    // the walk that took it had gone one(0), one(0), one(0), one(1), one(0), one(0), one(2)
    assertThat(found(generated(103, true), at -> at.place, 0).said())
        .contains(
            """
              one run: one(2), then one(0) → 20
              another: one(1), two(1), then one(0) → 0
            """);
    assertThat(found(generated(227, true), at -> at.place, 0).said())
        .contains("one run: no steps, then one(2) → 15\n  another: one(0), then one(2) → 0\n");
  }

  /** {@code count} switches, each set on or off, as the bits of a number. */
  private static Steps<Dial> switches(int count) {
    return steps(Dial::new)
        .step(
            "set",
            integers().atLeast(0).atMost(count - 1),
            booleans(),
            (set, at, on) -> set.at = on ? set.at | 1 << at : set.at & ~(1 << at));
  }

  private static List<Integer> runs(int after, IntPredicate may) {
    var limits = new Limits(Exhaustive.MOST, after, may);
    var searched = new Searched<>(switches(3), set -> set.at, limits);
    int tries = searched.found().tries();
    int first = searched.followed.indexOf(true);
    if (first >= 0) {
      assertThat(searched.followed.subList(first, searched.followed.size())).containsOnly(true);
    }
    return List.of(tries, first, searched.followed.size());
  }

  @Test
  void walksMakeFewerRunsAndOnceOneHasEveryRunIsFollowed() {
    assertThat(runs(NEVER, run -> true)).containsExactly(296, -1, 296);
    // the two runs at the start aren't sent to a state
    assertThat(runs(0, run -> true)).containsExactly(296, 2, 256);
    assertThat(runs(20, run -> true)).containsExactly(296, 20, 276);
    // from the first that may walk on, though none after may
    assertThat(runs(20, run -> run == 25)).containsExactly(296, 25, 296);
  }

  /** 60 states round, one way on from each, that fails at {@code breaks}. */
  private static Steps<Dial> ring(int breaks) {
    return steps(Dial::new)
        .step(
            "on",
            ring -> {
              ring.at = (ring.at + 1) % 60;
              assertThat(ring.at).isNotEqualTo(breaks);
            });
  }

  @Test
  void aWalkIsAsLongAsTheLongestRunFromTheStart() {
    for (int breaks : List.of(-1, 49, 50, 51)) {
      assertThat(found(ring(breaks), ring -> ring.at, 0).said())
          .isEqualTo(found(ring(breaks), ring -> ring.at, NEVER).said());
    }
    // two of no steps, and the 48 a walk took before it failed on the next, which is then run to
    assertThat(found(ring(49), ring -> ring.at, 0).tries()).isEqualTo(2 + 48);
  }

  @Test
  void aWalkThatTheLimitStopsSaysWhatItFound() {
    var said = found(switches(5), set -> set.at, Limits.after(0).most(55)).said();
    assertThat(said).contains("states so far: 18\n   the furthest: 4 steps in");
  }

  @Test
  void onceAWalkFailedTheLimitEndsTheSearchAsItDid() {
    int stopped = 0;
    for (int most = 1; most < 80; most++) {
      var failed = new boolean[1];
      var adds =
          steps(Dial::new)
              .step(
                  "add",
                  integers().atLeast(0).atMost(2),
                  (dial, by) -> {
                    dial.at = (dial.at + by) % 20;
                    failed[0] |= dial.at == 13;
                    if (dial.at == 13) {
                      throw new IllegalStateException("unlucky");
                    }
                  });
      var said = found(adds, dial -> dial.at, Limits.after(0).most(most)).said();
      assertThat(said.contains("add(")).as("%d: %s", most, said).isEqualTo(failed[0]);
      stopped += failed[0] ? 0 : 1;
    }
    assertThat(stopped).isBetween(5, 60);
  }

  /**
   * A ring of six states, two ways on from each to the next, whose {@code odd}th step, of all the
   * runs', stays where it is.
   */
  private static Steps<Dial> sticking(int odd) {
    var taken = new int[1];
    return steps(Dial::new)
        .step(
            "on",
            booleans(),
            (ring, either) -> {
              if (++taken[0] != odd) {
                ring.at = (ring.at + 1) % 6;
              }
            });
  }

  @Test
  void aRunThatStraysOnceIsSentAgain() {
    // how many of the 149 end as with no stray, and the runs they took to find it did: with a limit
    // for them all, with one that's soon reached, and with as many as visiting takes
    var expected =
        List.of(
            List.of(Exhaustive.MOST, 123, 310),
            List.of(20, 117, 268),
            List.of(19, 99, 142),
            List.of(14, 68, 0));
    for (var one : expected) {
      var limits = Limits.after(3).most(one.get(0));
      var steady = found(sticking(0), ring -> ring.at, limits);
      int same = 0;
      int more = 0;
      for (int odd = 1; odd < 150; odd++) {
        var strayed = found(sticking(odd), ring -> ring.at, limits);
        if (strayed.said().equals(steady.said())) {
          same++;
          more += strayed.tries() - steady.tries();
        }
      }
      assertThat(List.of(one.get(0), same, more)).isEqualTo(one);
    }
  }

  @Test
  void aSearchThatFindsRunsApartWithItsLastRunsStillShowsThem() {
    // as many runs as visiting takes, so as many compare
    Map.of(16L, 10, 26L, 14, 185L, 86, 660L, 22)
        .forEach((seed, most) -> {
          var property = forAll(generated(seed, true)).inEveryState(at -> at.place).limit(most);
          assertThatThrownBy(property::check)
              .as("model %d", seed)
              .hasMessageContaining("then go on differently");
        });
  }

  @Test
  void asManyOthersAreKeptAsThereAreRunsToCompareWhateverTheLimit() {
    var turns =
        steps(Dial::new)
            .step(
                "turn",
                integers().atLeast(0).atMost(299),
                (dial, by) -> dial.at = (dial.at + by) % 400);
    var searched = new Searched<>(turns, dial -> dial.at, Limits.after(0).most(200_000));
    assertThat(searched.found().said()).contains("334 of 119,601 other runs to them compared");
    assertThat(searched.search.kept()).isEqualTo(250 * 400);
  }

  private static final class Dial {
    int at;
  }

  /** Told the place before each turn of a dial, and by how much: where it goes, or -1 to say. */
  private interface Turned {
    int by(int at, int by);
  }

  /**
   * A dial of 400 places turned by up to 299: 120,000 ways, so the last 20,000 are walked, and the
   * places from 300 on are two turns in.
   */
  private static StatefulProperty<Dial> dial(Turned turned) {
    return forAll(
            steps(Dial::new)
                .step(
                    "turn",
                    integers().atLeast(0).atMost(299),
                    (dial, by) -> {
                      int to = turned.by(dial.at, by);
                      dial.at = to < 0 ? (dial.at + by) % 400 : to;
                    }))
        .inEveryState(dial -> dial.at)
        .limit(200_000);
  }

  /**
   * Two runs of no steps, each way on, and the runs that go on from 334 others, the last begun
   * before there had been 100,000.
   */
  private static final int DIALLED = 2 + 120_000 + 334 * 300;

  private String event() throws IOException {
    try (var files = Files.list(dir.resolve("events"))) {
      return Files.readString(files.findFirst().orElseThrow());
    }
  }

  @Test
  void aRunThatWalksCountsAsOneForEachWay() throws IOException {
    var taken = new int[1];
    dial(
            (at, by) -> {
              taken[0]++;
              return -1;
            })
        .check();
    assertThat(event()).containsPattern("\"tries\": ?" + DIALLED + "\\D");
    // each run from the start, 570,000: few ways are left past 100,000, and none far in; and 26 of
    // runs made twice, to check they go the same
    assertThat(taken[0]).isEqualTo(565_584 + 26);
  }

  @Test
  void aRunIsntWalkedOnOnceOneHasMarkedALabel() {
    var taken = new int[1];
    dial(
            (at, by) -> {
              taken[0]++;
              if (at == 1) {
                classify(by >= 100, "far");
              }
              return -1;
            })
        .check();
    assertThat(taken[0]).isEqualTo(570_000 + 26);
  }

  @Test
  void aFarFailureIsShownInTheFewestSteps() {
    var sticks =
        dial((at, by) -> {
          assertThat(at == 398 && by == 7).as("sticks").isFalse();
          return -1;
        });
    assertThatThrownBy(sticks::check)
        .hasMessageContaining("1. turn(99)")
        .hasMessageContaining("3. turn(7)")
        .hasMessageNotContaining("4. ")
        // the 398 places before it take 119,400 ways, and it 7: the rest walks took past it
        .hasMessageContaining("failed after 119,476 tries");
  }

  @Test
  void aLabelFirstMarkedByAWalkIsCountedRunByRun() throws IOException {
    dial(
            (at, by) -> {
              if (at >= 398) {
                classify(by < 100, "far");
              }
              return -1;
            })
        .check();
    // each way on from the last two places, which no run compared passes
    assertThat(event())
        .containsPattern("\"tries\": ?" + DIALLED + "\\D")
        .containsPattern("\"far\": ?200\\D");
  }

  @Test
  void aLabelTheStateMarksIsCountedForARunThatEndsThereNotOneThatPasses() throws IOException {
    dial((at, by) -> at == 398 && by == 7 ? 999 : (at + by) % 400)
        .inEveryState(dial -> {
          if (dial.at == 999) {
            classify(true, "off the dial");
          }
          return dial.at;
        })
        .check();
    // one way leads there, a walk's, and the 300 on from there pass through
    assertThat(event()).containsPattern("\"off the dial\": ?1\\D");
  }

  @Test
  void aWalksFailureNoShorterRunMeetsStillFails() {
    var stuck = new boolean[1];
    var sticks =
        dial((at, by) -> {
          if (at == 398 && by == 7 && !stuck[0]) {
            stuck[0] = true;
            throw new IllegalStateException("sticks once");
          }
          return -1;
        });
    assertThatThrownBy(sticks::check).hasMessageContaining("sticks once");
    assertThat(stuck[0]).isTrue();
  }

  /**
   * Two places, gone round by up to 2, whose key leaves out the steps taken so far: they say the
   * most a step may go round by, one that's {@code discarded}, and one that's {@code skipped}.
   */
  private static Found fickle(IntUnaryOperator most, IntUnaryOperator discarded, int skipped) {
    var steps =
        steps(At::new)
            .step(
                "go",
                fromState((At at) ->
                    integers()
                        .atLeast(0)
                        .atMost(most.applyAsInt(at.steps))
                        .map(by -> {
                          assume(by != discarded.applyAsInt(at.steps));
                          return by;
                        })),
                (at, by) -> {
                  assume(by != skipped);
                  at.steps++;
                  at.place = (at.place + by) % 2;
                });
    return found(steps, at -> at.place, 0);
  }

  private static final int NONE = 9;

  @Test
  void aRunShownHasTheStepItsSaidToTakeOrHasnt() {
    // after two steps, not at the start, it may go by 2
    assertThat(fickle(taken -> taken % 3 == 0 ? 1 : 2, taken -> NONE, 0).said())
        .contains("one run: no steps, then has no such step to take\n")
        .contains("another: go(1), go(1), then go(2) → 0\n");
    // from the start it may only go by 0, or by 1, which it skips
    assertThat(fickle(taken -> taken % 2 == 0 ? 1 : 2, taken -> NONE, 1).said())
        .contains("one run: go(0), then go(2) → 0\n")
        .contains("another: no steps, then has no such step to take\n");
  }

  @Test
  void aRunShownWhoseStepIsDiscardedIsTheShortest() {
    var found = fickle(taken -> taken % 2 == 0 ? 2 : 0, taken -> taken % 2, NONE);
    assertThat(found.said())
        .contains("one run: no steps, then a step whose draw is discarded\n")
        .contains("another: go(2), then go(0) → 0\n");
    // once: the longer run that found it isn't run to be shown
    assertThat(found.tries()).isEqualTo(9);
  }

  @Test
  void eachRunMadeAgainToFindWhereOneStrayedCountsToItsOwnLimit() {
    // one that compares strays: the runs made again leave fewer to compare
    assertThat(found(sticking(14), ring -> ring.at, Limits.after(3).most(14)).said())
        .contains("4 of 7 other runs to them compared");
    // one that visits does: they leave fewer to visit
    assertThat(found(sticking(8), ring -> ring.at, Limits.after(3).most(15)).said())
        .contains("15 runs didn't reach every state");
    // and once they've all been made, it isn't sent again
    assertThat(found(sticking(8), ring -> ring.at, Limits.after(3).most(10)).tries()).isEqualTo(11);
  }

  /** A dial of 40 turned by up to 2, which {@code turned} may fail. */
  private static StatefulProperty<Dial> small(Turned turned) {
    return forAll(
            steps(Dial::new)
                .step(
                    "turn",
                    integers().atLeast(0).atMost(2),
                    (dial, by) -> dial.at = (dial.at + by + turned.by(dial.at, by)) % 40))
        .inEveryState(dial -> dial.at)
        .walkingAfter(0);
  }

  @Test
  void ofFailuresOnlyWalksMeetTheFirstIsShown() {
    var failed = new ArrayList<Integer>();
    var sticks =
        small((at, by) -> {
          if (by == 1 && (at == 5 || at == 20) && !failed.contains(at)) {
            failed.add(at);
            throw new IllegalStateException("sticks at " + at);
          }
          return 0;
        });
    assertThatThrownBy(sticks::check).hasMessageContaining("sticks at " + 5);
    assertThat(failed).containsExactly(5, 20);
  }

  @Test
  void aBudgetSpentOnceAWalkFailedEndsTheSearchAsItDid() {
    System.setProperty(Settings.BUDGET, "1s");
    try {
      var sticks =
          small((at, by) -> {
            if (at == 5 && by == 1) {
              try {
                Thread.sleep(1100);
              } catch (InterruptedException interrupted) {
                throw new AssertionError(interrupted);
              }
              throw new IllegalStateException("sticks");
            }
            return 0;
          });
      assertThatThrownBy(sticks::check)
          .hasMessageContaining("sticks")
          .hasMessageContaining("failed after 14 tries");
    } finally {
      System.clearProperty(Settings.BUDGET);
    }
  }

  /** Its budget spent, a search with a walk's failure still to say makes that run last. */
  @Test
  void aSearchStoppedEarlyStillFailsAsAWalkDid() throws StateSearch.Stopped {
    var turns =
        steps(Dial::new)
            .step(
                "turn",
                integers().atLeast(0).atMost(9),
                (dial, by) -> {
                  if ((dial.at == 5 || dial.at == 6) && by == 0) {
                    throw new IllegalStateException("sticks");
                  }
                  dial.at = (dial.at + by) % 40;
                });
    var searched = new Searched<>(turns, dial -> dial.at, Limits.after(0));
    var search = searched.search;
    assertThat(search.breaks()).isFalse();
    var broke = new ArrayList<String>();
    while (broke.size() < 2) {
      var made = searched.made();
      if (made.failure().isEmpty()) {
        search.went(made.choices().drawn());
      } else {
        assertThat(search.failed(made.choices().drawn())).isPositive();
        broke.add(made.choices().drawn().text());
      }
    }
    assertThat(search.breaking()).isFalse();
    assertThat(search.breaks()).isTrue();
    assertThat(search.breaking()).isTrue();
    var again = searched.made();
    assertThat(again.failure()).endsWith("threw: turn(0)");
    assertThat(again.choices().drawn().text()).isEqualTo(broke.get(0)).isNotEqualTo(broke.get(1));
  }

  @Test
  void aSavedRunIsntOneOfTheSearchs() throws IOException {
    System.setProperty(Settings.RECORD, "true");
    var breaks = new int[] {5};
    var adds =
        forAll(
                steps(Dial::new)
                    .step(
                        "add",
                        integers().atLeast(0).atMost(2),
                        (dial, by) -> {
                          dial.at = (dial.at + by) % 9;
                          assertThat(dial.at).isNotEqualTo(breaks[0]);
                        }))
            .inEveryState(dial -> dial.at);
    assertThatThrownBy(adds::check).hasMessageContaining("add(");
    breaks[0] = -1;
    adds.check();
    // the corpus's, two of no steps, 27 ways, and the 3 on from 19 others
    assertThat(event()).containsPattern("\"tries\": ?" + (1 + 2 + 27 + 19 * 3) + "\\D");
  }

  @Test
  void aRunThatIsntFollowedDrawsItsStepsBeforeItTakesAny() {
    var playing = new boolean[1];
    var by =
        integers()
            .atLeast(0)
            .atMost(2)
            .map(drawn -> {
              assertThat(playing[0]).isFalse();
              return drawn;
            });
    forAll(
            steps(
                    () -> {
                      playing[0] = true;
                      return new Dial();
                    })
                .step("add", by, (Dial dial, Integer added) -> dial.at = (dial.at + added) % 9))
        .inEveryState(dial -> {
          playing[0] = false;
          return dial.at;
        })
        .check();
  }
}
