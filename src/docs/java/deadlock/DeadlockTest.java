package deadlock;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.lang.management.ManagementFactory;
import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class DeadlockTest {
  private static final Duration LIMIT = Duration.ofSeconds(2);

  // snippet: deadlock-regression
  /**
   * TLC's trace on real threads: w1 moves London to New York while w2
   * moves New York to London, each pausing after its first lock.
   */
  static void twoMovesAtOnce(Transfers desk) throws InterruptedException {
    var interleaving = new Interleaving();
    var london = new Book("London", 80, 100, interleaving.lockFor("London"));
    var newYork = new Book("NewYork", 80, 100, interleaving.lockFor("NewYork"));
    var w1 = worker("w1", () -> desk.move(london, newYork, 15));
    var w2 = worker("w2", () -> desk.move(newYork, london, 15));
    w1.join(LIMIT.toMillis());
    w2.join(LIMIT.toMillis());
    if (w1.isAlive() || w2.isAlive()) {
      assertTrue(deadlocked(), "the moves are stuck, but not deadlocked");
      var stuck = interleaving.whatHolds(w1) + "; " + interleaving.whatHolds(w2);
      fail("deadlock: " + stuck);
    }
  }

  @Test
  void theFixFinishes() throws InterruptedException {
    twoMovesAtOnce(new OrderedTransferDesk());
  }

  @Test
  @Tag("failing")
  void theInheritedDeskDeadlocks() throws InterruptedException {
    twoMovesAtOnce(new TransferDesk());
  }

  /** A started worker: a daemon, so a stuck one can't keep the JVM running. */
  private static Thread worker(String name, Runnable work) {
    var thread = new Thread(work, name);
    thread.setDaemon(true);
    thread.start();
    return thread;
  }

  /** Whether the JVM finds threads waiting on each other's locks. */
  private static boolean deadlocked() {
    return ManagementFactory.getThreadMXBean().findDeadlockedThreads() != null;
  }
  // end snippet
}
