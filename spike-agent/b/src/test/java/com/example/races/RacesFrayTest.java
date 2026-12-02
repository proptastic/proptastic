package com.example.races;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.extension.ExtendWith;
import org.pastalab.fray.junit.junit5.FrayTestExtension;
import org.pastalab.fray.junit.junit5.annotations.FrayTest;

/** SPIKE: the same five races as plain two-thread tests, each run by Fray. */
@ExtendWith(FrayTestExtension.class)
class RacesFrayTest {
  private static void both(Runnable first, Runnable second) throws InterruptedException {
    var one = new Thread(first);
    var two = new Thread(second);
    one.start();
    two.start();
    one.join();
    two.join();
  }

  @FrayTest(iterations = 1000)
  void lostUpdate() throws InterruptedException {
    var counter = new Counter();
    both(counter::increment, counter::increment);
    assertEquals(2, counter.count());
  }

  @FrayTest(iterations = 1000)
  void synchronizedOnly() throws InterruptedException {
    var account = new SyncAccount();
    var first = new AtomicBoolean();
    var second = new AtomicBoolean();
    both(() -> first.set(account.withdraw(60)), () -> second.set(account.withdraw(60)));
    assertFalse(first.get() && second.get(), "both withdrawals of 60 from 100 were paid");
  }

  @FrayTest(iterations = 1000)
  void missingLock() throws InterruptedException {
    var tally = new Tally();
    both(() -> tally.add(1), () -> tally.addUnlocked(1));
    assertEquals("total 2", tally.toString());
  }

  @FrayTest(iterations = 1000)
  void deadlockThroughSynchronized() throws InterruptedException {
    var transfers = new Transfers();
    both(() -> transfers.move(true), () -> transfers.move(false));
  }

  @FrayTest(iterations = 1000)
  void checkThenPut() throws InterruptedException {
    var registry = new Registry();
    var first = new AtomicBoolean();
    var second = new AtomicBoolean();
    both(() -> first.set(registry.register("ada")), () -> second.set(registry.register("ada")));
    assertFalse(first.get() && second.get(), "both registrations of ada succeeded");
  }
}
