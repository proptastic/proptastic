package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.Manifest;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

/**
 * How many tries a stateful property makes unless it says (decision 185): 500 for each step it can
 * take, and at least 1,000, as a bug needs its steps in an order.
 */
class StatefulTriesTest {
  @TempDir Path dir;

  @BeforeEach
  void quietly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.DIR, dir.toString());
  }

  @AfterEach
  void asBefore() {
    System.clearProperty(Settings.REPLAY);
    System.clearProperty(Settings.DIR);
    System.clearProperty(Settings.TRIES);
    System.clearProperty(Settings.SHRINK);
  }

  /** A count, and the steps each try took on it. */
  static final class Counter {
    int value;
  }

  /** Steps on a count, {@code count} of them, each starting a try counted in {@code started}. */
  private static Steps<Counter> counting(int count, AtomicInteger started) {
    var steps =
        steps(() -> {
          started.incrementAndGet();
          return new Counter();
        });
    for (int step = 0; step < count; step++) {
      int by = step + 1;
      steps = steps.step("add " + by, counter -> counter.value += by);
    }
    return steps;
  }

  /** The tries the manifest says the last property made. */
  private int triesInTheManifest() throws Exception {
    var manifest = JsonMapper.builder().build().readTree(dir.resolve(Manifest.FILE).toFile());
    return manifest.get("properties").get(0).get("tries").asInt();
  }

  @Test
  void aStatefulPropertyMakesFiveHundredTriesForEachStep() throws Exception {
    var started = new AtomicInteger();
    forAll(counting(4, started)).seed(0x5eed).allow("nondeterministic", "counts its tries").check();
    assertEquals(2_000, started.get());
    assertEquals(2_000, triesInTheManifest());
  }

  @Test
  void aStatefulPropertyMakesAThousandTriesAtLeast() throws Exception {
    var started = new AtomicInteger();
    forAll(counting(1, started)).seed(0x5eed).allow("nondeterministic", "counts its tries").check();
    assertEquals(1_000, started.get());
    assertEquals(1_000, triesInTheManifest());
  }

  /** A step as a record, whatever records the domain draws, is one step to pick. */
  @Test
  void stepsAsRecordsMakeAThousand() throws Exception {
    var started = new AtomicInteger();
    var records =
        steps(
            () -> {
              started.incrementAndGet();
              return new Counter();
            },
            integers().atLeast(0).atMost(3),
            (Counter counter, Integer amount) -> counter.value += amount);
    forAll(records).seed(0x5eed).allow("nondeterministic", "counts its tries").check();
    assertEquals(1_000, started.get());
  }

  @Test
  void triesItSaysWin() throws Exception {
    var started = new AtomicInteger();
    forAll(counting(4, started))
        .tries(7)
        .seed(0x5eed)
        .allow("nondeterministic", "counts its tries")
        .check();
    assertEquals(7, started.get());
    assertEquals(7, triesInTheManifest());
  }

  @Test
  void theTriesSettingWinsOverTheStatefulDefault() throws Exception {
    System.setProperty(Settings.TRIES, "3");
    var started = new AtomicInteger();
    forAll(counting(4, started)).seed(0x5eed).allow("nondeterministic", "counts its tries").check();
    assertEquals(3, started.get());
    assertEquals(3, triesInTheManifest());
  }

  @Test
  void aPropertyOfValuesStillMakesAHundred() throws Exception {
    var tried = new AtomicInteger();
    forAll(integers())
        .seed(0x5eed)
        .allow("nondeterministic", "counts its tries")
        .check(number -> tried.incrementAndGet());
    assertEquals(100, tried.get());
    assertEquals(100, triesInTheManifest());
  }

  @Test
  void theDefaultIsFiveHundredForEachStepAndAThousandAtLeast() {
    assertEquals(1_000, Settings.statefulTries(1));
    assertEquals(1_000, Settings.statefulTries(2));
    assertEquals(1_500, Settings.statefulTries(3));
    assertEquals(6_000, Settings.statefulTries(12));
  }

  /**
   * A seed draws the same inputs: the first 100 runs of the stateful default are the runs 100 tries
   * drew, so a failure a default run found within 100 tries is found again.
   */
  @Test
  void theFirstHundredRunsAreTheOnesAHundredTriesDrew() {
    var hundred = runsDrawn(100);
    var byDefault = runsDrawn(-1);
    assertEquals(1_500, byDefault.size());
    assertEquals(hundred, byDefault.subList(0, 100));
  }

  /**
   * Each run's steps, as taken, in order: {@code tries} of them, or the default's when negative.
   */
  private static List<String> runsDrawn(int tries) {
    var runs = new ArrayList<String>();
    var steps =
        steps(
                () -> {
                  runs.add("");
                  return new Counter();
                })
            .step("add", integers().atLeast(0).atMost(9), (counter, amount) -> mark(runs, amount))
            .step("double", counter -> mark(runs, "double"))
            .step("reset", counter -> mark(runs, "reset"));
    var property = forAll(steps).seed(0x5eed).allow("nondeterministic", "records its runs");
    (tries < 0 ? property : property.tries(tries)).check();
    return runs;
  }

  private static void mark(List<String> runs, Object step) {
    runs.set(runs.size() - 1, runs.get(runs.size() - 1) + " " + step);
  }

  /**
   * The guides' race, which the spectastic spike's test missed at 100 tries: three orders of 15 can
   * all pass a check that forgets what's reserved, from 70 of a limit of 100. A try finds it about
   * once in 300, so the default finds it from every seed, and 100 tries from fewer than half.
   */
  @Test
  void theDefaultFindsTheRaceThatAHundredTriesMiss() {
    System.setProperty(Settings.SHRINK, "false");
    int foundInAHundred = 0;
    for (long seed = 1; seed <= 20; seed++) {
      long each = seed;
      assertThrows(PropertyFailure.class, () -> forAll(theRace()).seed(each).check());
      try {
        forAll(theRace()).seed(each).tries(100).check();
      } catch (PropertyFailure found) {
        foundInAHundred++;
      }
    }
    assertThat(foundInAHundred).isLessThan(10);
  }

  /** Orders on a desk that checks each against its position alone, and the world around it. */
  static final class RaceDesk {
    long position = 70;
    long filled;
    final Set<String> placed = new HashSet<>();
    final Set<String> live = new HashSet<>();

    void reserve(String order) {
      if (placed.add(order) && position + 15 <= 100) {
        live.add(order);
      }
    }

    void execute(String order) {
      if (live.remove(order)) {
        position += 15;
        filled += 15;
      }
    }
  }

  private static Steps<RaceDesk> theRace() {
    var orders = elements("A", "B", "C");
    return steps(RaceDesk::new)
        .step("reserve", orders, RaceDesk::reserve)
        .step("execute", orders, RaceDesk::execute)
        .step("crash", orders, (desk, order) -> desk.live.remove(order))
        .step("time passes", desk -> {})
        .invariant("within the limit", desk -> 70 + desk.filled <= 100);
  }
}
