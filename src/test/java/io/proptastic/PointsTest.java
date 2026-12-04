package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import org.junit.jupiter.api.Test;

/**
 * Points as the agent's rewritten code calls them (decision 65), written out by hand, so the
 * library's scheduler is held to them without the agent: points, monitors, locks, conditions, waits
 * and notifies, on a schedule and off one.
 */
class PointsTest {
  /** A count as the agent rewrites it: a point before its read and its write. */
  static final class Counter {
    private int count;

    void increment() {
      Points.point("reads Counter.count");
      int read = count;
      Points.point("writes Counter.count");
      count = read + 1;
    }

    @Override
    public String toString() {
      return "count " + count;
    }
  }

  /** Two monitors taken in either order, as rewritten: told to proptastic before and after. */
  static final class Transfers {
    private final Object london = new Object();
    private final Object newYork = new Object();

    void move(boolean fromLondon) {
      var first = fromLondon ? london : newYork;
      var second = fromLondon ? newYork : london;
      Points.monitorEnter(first, this);
      synchronized (first) {
        Points.monitorEnter(second, this);
        synchronized (second) {
          Points.monitorExit(second);
        }
        Points.monitorExit(first);
      }
    }
  }

  /** One slot, waited on as rewritten: {@code waitOn} and {@code notifyAllOn} for its own. */
  static final class Mailbox {
    private final Object slot = new Object();
    private final boolean checksOnce;
    private String letter;

    Mailbox(boolean checksOnce) {
      this.checksOnce = checksOnce;
    }

    String relay(String sent) throws InterruptedException {
      put(sent);
      return take();
    }

    private void put(String sent) throws InterruptedException {
      Points.monitorEnter(slot, this);
      synchronized (slot) {
        do {
          if (letter != null) {
            Points.waitOn(slot);
          }
        } while (!checksOnce && letter != null);
        letter = sent;
        Points.notifyAllOn(slot);
        Points.monitorExit(slot);
      }
    }

    private String take() throws InterruptedException {
      Points.monitorEnter(slot, this);
      synchronized (slot) {
        while (letter == null) {
          Points.waitOn(slot);
        }
        var taken = letter;
        letter = null;
        Points.notifyAllOn(slot);
        Points.monitorExit(slot);
        return taken;
      }
    }
  }

  /** A queue on a lock and its condition, as rewritten. */
  static final class Handoff {
    private final ReentrantLock lock = new ReentrantLock();
    private final Condition filled = Points.newCondition(lock);
    private int items;

    void put() {
      Points.lock(lock);
      try {
        items++;
        Points.signalAll(filled);
      } finally {
        Points.unlock(lock);
      }
    }

    void take() throws InterruptedException {
      Points.lock(lock);
      try {
        while (items == 0) {
          Points.await(filled);
        }
        items--;
      } finally {
        Points.unlock(lock);
      }
    }
  }

  @Test
  void aLostUpdateIsFoundAndThePointNamed() {
    var said =
        assertThrows(
                AssertionError.class,
                () ->
                    forAll(steps(Counter::new).step("increment", Counter::increment))
                        .threads(2)
                        .seed(1)
                        .check())
            .getMessage();
    assertThat(said).contains("paused before it writes Counter.count");
  }

  @Test
  void aDeadlockNamesEachMonitorByItsField() {
    var said =
        assertThrows(
                AssertionError.class,
                () ->
                    forAll(steps(Transfers::new).step("move", booleans(), Transfers::move))
                        .threads(2)
                        .seed(1)
                        .check())
            .getMessage();
    assertThat(said)
        .contains("monitor of Transfers.london")
        .contains("monitor of Transfers.newYork");
  }

  @Test
  void waitingInALoopPassesAndWaitingOnceIsFound() {
    forAll(
            steps(() -> new Mailbox(false))
                .step("relay", elements("a", "b"), (box, sent) -> record(box.relay(sent))))
        .threads(2)
        .seed(1)
        .check();
    // two relays on one thread, one on the other: every schedule of them is tried
    assertThrows(
        AssertionError.class,
        () ->
            forAll(
                    steps(() -> new Mailbox(true))
                        .step("relay", elements("a", "b"), (box, sent) -> record(box.relay(sent))))
                .threads(2)
                .example(thread(step("relay", "a"), step("relay", "b")), thread(step("relay", "b")))
                .check());
  }

  @Test
  void aConditionPutAndTakenPasses() {
    forAll(
            steps(Handoff::new)
                .step(
                    "putThenTake",
                    handoff -> {
                      handoff.put();
                      handoff.take();
                    }))
        .threads(2)
        .seed(1)
        .check();
  }

  @Test
  void aTimedWaitWakesWhenNothingElseCanRun() {
    var pause = new Object();
    forAll(
            steps(Object::new)
                .step(
                    "pause",
                    state -> {
                      Points.monitorEnter(pause, state);
                      synchronized (pause) {
                        Points.waitOn(pause, 5);
                        Points.monitorExit(pause);
                      }
                    }))
        .threads(2)
        .tries(20)
        .seed(1)
        .check();
  }

  @Test
  void offAScheduleEachDoesThePlainThing() throws InterruptedException {
    var lock = new ReentrantLock();
    Points.point("reads nothing");
    Points.lock(lock);
    Points.unlock(lock);
    Points.lockInterruptibly(lock);
    Points.unlock(lock);
    assertTrue(Points.tryLock(lock));
    Points.unlock(lock);
    assertTrue(Points.tryLock(lock, 1, TimeUnit.MILLISECONDS));
    var condition = Points.newCondition(lock);
    assertTrue(lock.isHeldByCurrentThread());
    Points.signal(condition);
    Points.signalAll(condition);
    Points.unlock(lock);
    var monitor = new Object();
    Points.monitorEnter(monitor);
    Points.monitorEnter(monitor, this);
    Points.monitorExit(monitor);
    synchronized (monitor) {
      Points.notifyOn(monitor);
      Points.notifyAllOn(monitor);
      Points.waitOn(monitor, 1);
      Points.waitOn(monitor, 1, 0);
    }
  }

  @Test
  void aMonitorIsNamedByTheFieldThatHoldsItElseByItsClass() {
    var transfers = new Transfers();
    assertThat(Monitors.kind(transfers.london, transfers)).isEqualTo("monitor of Transfers.london");
    assertThat(Monitors.kind(transfers, transfers)).isEqualTo("monitor of Transfers");
    assertThat(Monitors.kind(new Object(), transfers)).isEqualTo("monitor of Object");
    assertThat(Monitors.kind(Holder.SHARED, Holder.class)).isEqualTo("monitor of Holder.SHARED");
    assertThat(Monitors.byClass(new ReentrantLock())).isEqualTo("ReentrantLock");
  }

  /** A static monitor, as {@code synchronized (SHARED)} in static code takes it. */
  static final class Holder {
    static final Object SHARED = new Object();
    private final int size = 1;

    int size() {
      return size;
    }
  }

  /** A loop over a field, as rewritten: a point at each read, thousands in one step. */
  static final class Totals {
    private final int[] items = new int[1_000];
    private int total;

    void sum() {
      int sum = 0;
      for (int item = 0; item < items.length; item++) {
        Points.point("reads Totals.items");
        sum += items[item];
      }
      Points.point("writes Totals.total");
      total = sum;
    }

    int total() {
      return total;
    }
  }

  /**
   * A step past its points' budget runs on without switching (decision 74): a loop of thousands of
   * reads doesn't make thousands of choices, and the pass says it stopped switching there.
   */
  @Test
  void aStepPastItsPointsBudgetRunsOnAndThePassSaysSo() {
    var printed = new java.io.ByteArrayOutputStream();
    var before = System.out;
    System.setOut(new java.io.PrintStream(printed, true, java.nio.charset.StandardCharsets.UTF_8));
    try {
      forAll(
              steps(Totals::new)
                  .step("sum", Totals::sum)
                  .invariant("never negative", totals -> totals.total() >= 0))
          .threads(2)
          .tries(5)
          .seed(1)
          .check();
    } finally {
      System.setOut(before);
    }
    assertThat(printed.toString(java.nio.charset.StandardCharsets.UTF_8))
        .contains("! a step passed 100 switch points in its own code");
  }

  /** A field read as the agent rewrites one by reflection: noted, not a point. */
  static final class Reflected {
    private int count;

    synchronized void read() {
      Points.unswitched("Reflected.read reads or writes a field by reflection, Field.getInt");
      count = count + 0;
    }

    @Override
    public synchronized String toString() {
      return "count " + count;
    }
  }

  /**
   * A call no point can be put inside is said by the next pass, once (decision 65): the pass claims
   * no more than it searched.
   */
  @Test
  void aPassSaysOnceWhatTheCodeDidThatNoPointCanBePutInside() {
    var reading =
        forAll(steps(Reflected::new).step("read", Reflected::read)).threads(2).tries(3).seed(1);
    var first = printed(reading::check);
    assertThat(first)
        .contains(
            "\n! Reflected.read reads or writes a field by reflection, Field.getInt:"
                + " a race there can be missed");
    assertThat(printed(reading::check)).doesNotContain("Field.getInt");
  }

  private static String printed(Runnable run) {
    var printed = new java.io.ByteArrayOutputStream();
    var before = System.out;
    System.setOut(new java.io.PrintStream(printed, true, java.nio.charset.StandardCharsets.UTF_8));
    try {
      run.run();
    } finally {
      System.setOut(before);
    }
    return printed.toString(java.nio.charset.StandardCharsets.UTF_8);
  }

  @Test
  void aRaceWithinTheBudgetIsStillFound() {
    assertThrows(
        AssertionError.class,
        () ->
            forAll(steps(Counter::new).step("increment", Counter::increment))
                .threads(2)
                .seed(1)
                .check());
  }
}
