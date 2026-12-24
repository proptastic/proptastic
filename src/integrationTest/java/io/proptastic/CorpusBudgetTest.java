package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.Settings;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The corpus, budgets and profiles, end to end.
 *
 * <p>The budget's test, whose tries sleep, is in the integration tier; CorpusTest has the rest.
 */
class CorpusBudgetTest {
  @TempDir Path dir;

  private Path corpus;

  @BeforeEach
  void quietly() {
    corpus = dir.resolve("corpus");
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.DIR, dir.toString());
    System.setProperty(Settings.CORPUS, corpus.toString());
    System.setProperty(Settings.SHRINK, "false");
  }

  @AfterEach
  void asBefore() {
    for (var key :
        List.of(
            Settings.REPLAY,
            Settings.DIR,
            Settings.CORPUS,
            Settings.SHRINK,
            Settings.RECORD,
            Settings.REKEY,
            Settings.TRIES,
            Settings.BUDGET,
            Settings.PROFILE)) {
      System.clearProperty(key);
    }
  }

  /** A budget that runs out passes the property, with a note on stderr. */
  @Test
  void aBudgetThatRunsOutPasses() {
    System.setProperty(Settings.BUDGET, "30ms");
    var count = new int[1];
    forAll(integers())
        .tries(1_000_000)
        .check(number -> {
          count[0]++;
          Thread.sleep(1);
        });
    assertTrue(count[0] > 0 && count[0] < 1_000_000, "ran " + count[0]);
  }

  /** A count of the steps run, made afresh for each run. */
  static final class Counter {
    int steps;
  }

  /**
   * Steps' runs stop when the budget runs out, on one thread or on several, and pass. It counts the
   * states made, as a run may draw no step.
   */
  @Test
  void stepsAndThreadsStopWhenTheBudgetRunsOut() {
    System.setProperty(Settings.BUDGET, "30ms");
    var counted = new int[1];
    var steps =
        steps(
                () -> {
                  counted[0]++;
                  return new Counter();
                })
            .step(
                "count",
                integers(),
                (counter, number) -> {
                  counter.steps++;
                });
    forAll(steps).tries(1_000_000).check();
    assertTrue(counted[0] > 0 && counted[0] < 1_000_000, "ran " + counted[0]);
    counted[0] = 0;
    forAll(steps).threads(2).tries(1_000_000).check();
    assertTrue(counted[0] > 0 && counted[0] < 1_000_000, "ran " + counted[0]);
  }

  /** A budget that runs out before every value ran doesn't say every value passed. */
  @Test
  void aBudgetThatRunsOutBeforeEveryValueSaysNoMore() {
    System.setProperty(Settings.BUDGET, "30ms");
    var was = System.out;
    var out = new java.io.ByteArrayOutputStream();
    System.setOut(new java.io.PrintStream(out, true, java.nio.charset.StandardCharsets.UTF_8));
    try {
      forAll(integers().atLeast(1).atMost(1_000)).exhaustively().check(number -> Thread.sleep(1));
    } finally {
      System.setOut(was);
    }
    assertFalse(out.toString(java.nio.charset.StandardCharsets.UTF_8).contains("every value"));
  }
}
