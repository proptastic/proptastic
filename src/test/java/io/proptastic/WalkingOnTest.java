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
import java.util.List;
import java.util.Objects;
import java.util.SplittableRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.Function;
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
    for (var key : List.of(Settings.REPLAY, Settings.DIR, Settings.CORPUS, Events.SETTING)) {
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

  private static <S> Made made(Script<S> script, Places<S> places, StateSearch search) {
    var next = search.next();
    var choices = search.follows(true) ? Choices.followed(next) : Choices.replay(next);
    try {
      script.play(new Source(choices).draw(script.runs()), places);
      return new Made(choices, false, "");
    } catch (Source.Rejected rejected) {
      return new Made(choices, true, "");
    } catch (Throwable failure) {
      return new Made(choices, false, Objects.toString(failure.getMessage()));
    }
  }

  /**
   * Every run a search of {@code steps} asks for, walking on after {@code after} of them, each made
   * as a property's run makes it.
   */
  private static <S> Found found(Steps<S> steps, Function<S, Object> state, int after) {
    var script = steps.script();
    var places = new Places<S>(state, script.records(), Exhaustive.MOST, new Script.After<S>() {});
    var search = new StateSearch(places, Show.anywhere(), Exhaustive.MOST).walkingAfter(after);
    int tries = 0;
    try {
      while (!search.done()) {
        boolean breaking = search.breaking();
        var made = made(script, places, search);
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
   * The model {@code seed} generates: steps drawn ahead or from the state, some discarded, some not
   * allowed; {@code hidden} where its key leaves out what a step depends on.
   */
  private static Steps<At> generated(long seed, boolean hidden) {
    var random = new SplittableRandom(seed);
    int states = 1 + random.nextInt(40);
    int most = random.nextInt(6);
    int kind = random.nextInt(4);
    int gated = random.nextInt(states);
    var to = table(random, states, 2 * most + 2);
    int trips = 2 + random.nextInt(6);
    BiConsumer<At, Integer> act =
        (at, way) -> {
          int next = to[at.place][way];
          assume(next != SKIPS);
          if (next == THROWS) {
            throw new IllegalStateException("boom");
          }
          at.steps++;
          at.place = next >= 0 && hidden && at.steps % trips == 0 ? 0 : next;
        };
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
          // each on its key's line, or on those after it
          var runs = walked.said().replaceAll("\\s+", " ").split(" one run: | another: | ! ", -1);
          assertThat(runs[1]).as(walked.said()).isNotEqualTo(runs[2]);
          toldApart++;
        }
      }
    }
    assertThat(toldApart).isGreaterThan(100);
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
    // from the start, the 120,000 ways alone take 339,900 steps
    assertThat(taken[0]).isLessThan(600_000);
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
        .hasMessageNotContaining("4. ");
  }

  @Test
  void aLabelFirstMarkedByAWalkIsCountedRunByRun() throws IOException {
    dial(
            (at, by) -> {
              if (at == 399) {
                classify(by >= 100, "far");
              }
              return -1;
            })
        .check();
    // each way on from the last place, which no run compared passes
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

  /** Its budget spent, a search with a walk's failure still to say makes that run last. */
  @Test
  void aSearchStoppedEarlyStillFailsAsAWalkDid() throws StateSearch.Stopped {
    var script =
        steps(Dial::new)
            .step(
                "turn",
                integers().atLeast(0).atMost(9),
                (dial, by) -> {
                  if (dial.at == 5 && by == 0) {
                    throw new IllegalStateException("sticks");
                  }
                  dial.at = (dial.at + by) % 40;
                })
            .script();
    var places =
        new Places<Dial>(
            dial -> dial.at, script.records(), Exhaustive.MOST, new Script.After<>() {});
    var search = new StateSearch(places, Show.anywhere(), Exhaustive.MOST).walkingAfter(0);
    while (true) {
      assertThat(search.breaks()).isFalse();
      var made = made(script, places, search);
      if (!made.failure().isEmpty()) {
        assertThat(search.failed(made.choices().drawn())).isPositive();
        break;
      }
      search.went(made.choices().drawn());
    }
    assertThat(search.breaking()).isFalse();
    assertThat(search.breaks()).isTrue();
    assertThat(search.breaking()).isTrue();
    assertThat(made(script, places, search).failure()).endsWith("threw: turn(0)");
  }

  @Test
  void aWalkStopsOnceItHasTakenASecond() {
    assertThat(StateGraph.tookLong(TimeUnit.SECONDS.toNanos(1))).isFalse();
    assertThat(StateGraph.tookLong(TimeUnit.SECONDS.toNanos(1) + 1)).isTrue();
  }
}
