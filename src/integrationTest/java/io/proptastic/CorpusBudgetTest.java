package io.proptastic;

import static io.proptastic.Proptastic.*;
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
        .check(
            number -> {
              count[0]++;
              Thread.sleep(1);
            });
    assertTrue(count[0] > 0 && count[0] < 1_000_000, "ran " + count[0]);
  }
}
