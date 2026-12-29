package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A search over every state whose budget runs out once a run that walked on has failed. */
class WalkingOnBudgetTest {
  @TempDir Path dir;

  @BeforeEach
  void quietly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.DIR, dir.toString());
    System.setProperty(Settings.BUDGET, "1s");
  }

  @AfterEach
  void asBefore() {
    System.clearProperty(Settings.REPLAY);
    System.clearProperty(Settings.DIR);
    System.clearProperty(Settings.BUDGET);
  }

  private static final class Dial {
    int at;

    void turn(int by) throws InterruptedException {
      if (at == 5 && by == 1) {
        Thread.sleep(1100);
        throw new IllegalStateException("sticks");
      }
      at = (at + by) % 40;
    }
  }

  @Test
  void itEndsTheSearchAsTheWalkDid() {
    var turns = steps(Dial::new).step("turn", integers().atLeast(0).atMost(2), Dial::turn);
    var sticks = forAll(turns).inEveryState(dial -> dial.at).walkingAfter(0);
    var said = assertThrows(PropertyFailure.class, sticks::check).getMessage();
    assertTrue(said.contains("sticks"), said);
    // the tries it had made, not those a run straight to it would take
    assertTrue(said.contains("failed after 14 tries"), said);
  }
}
