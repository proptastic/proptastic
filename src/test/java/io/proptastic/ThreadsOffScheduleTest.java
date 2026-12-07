package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.Setting;
import io.proptastic.core.Settings;
import java.nio.file.Path;
import java.util.concurrent.locks.ReentrantLock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Steps on threads: the schedules tried, what fails, what a failure says, and that it repeats.
 *
 * <p>What needs no threads on a schedule; ThreadsTest, in the integration tier, runs them.
 */
class ThreadsOffScheduleTest {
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
    System.clearProperty(Settings.SHRINK);
    System.clearProperty(Settings.SEED);
    System.clearProperty(Setting.EVENTS.property());
    Schedule.stuckAfter = Schedule.STUCK;
  }

  /** An account guarded by a lock: {@code withdraw} holds it throughout; {@code check} doesn't. */
  static final class Account {
    private final ReentrantLock lock;
    private long balance;

    Account(long balance, ReentrantLock lock) {
      this.balance = balance;
      this.lock = lock;
    }

    boolean withdraw(long amount) {
      lock.lock();
      try {
        if (balance < amount) {
          return false;
        }
        balance -= amount;
        return true;
      } finally {
        lock.unlock();
      }
    }

    /** Check then act: the balance is checked under the lock, then taken under it again. */
    boolean withdrawInTwo(long amount) {
      boolean enough;
      lock.lock();
      try {
        enough = balance >= amount;
      } finally {
        lock.unlock();
      }
      if (!enough) {
        return false;
      }
      lock.lock();
      try {
        balance -= amount;
      } finally {
        lock.unlock();
      }
      return true;
    }

    @Override
    public String toString() {
      return "balance " + balance;
    }
  }

  private static Steps<Account> anAccount() {
    return steps(() -> new Account(100, lock("account")))
        .step(
            "withdraw",
            longs().atLeast(1).atMost(100),
            (account, amount) -> record(account.withdraw(amount)));
  }

  @Test
  void aRunCutShortClaimsOnlyTheBoundsItFinished() {
    var searched = new Searched();
    searched.add(new Searched.Run(2, 40));
    searched.add(new Searched.Run(2, 60));
    searched.add(new Searched.Run(1, 900));
    assertEquals(
        "every schedule with up to 2 preemptions on 2 runs, up to 1 on 1 run: 1,000",
        searched.said());
    var cut = new Searched();
    cut.add(new Searched.Run(-1, 1_000));
    assertEquals("the first 1,000 schedules: 1,000", cut.said());
    var one = new Searched();
    one.add(new Searched.Run(1, 7));
    assertEquals("every schedule with up to 1 preemption: 7", one.said());
  }

  @Test
  void aPinIsAThreadForEachThread() {
    var threaded = forAll(anAccount()).threads(2);
    var oneThread = thread(step("withdraw", 1L));
    assertThrows(IllegalArgumentException.class, () -> threaded.example(oneThread));
    assertThrows(
        IllegalArgumentException.class,
        () -> threaded.example(step("withdraw", 1L), step("withdraw", 1L)));
    assertThrows(
        IllegalStateException.class,
        () -> forAll(anAccount()).example(step("withdraw", 1L)).threads(2));
    assertThrows(IllegalArgumentException.class, () -> forAll(anAccount()).threads(0));
  }

  @Test
  void aLockOffAScheduleIsAPlainLock() {
    var account = new Account(100, lock("account"));
    assertTrue(account.withdraw(60));
    assertFalse(account.withdrawInTwo(60));
    assertThrows(UnsupportedOperationException.class, () -> lock("account").newCondition());
    record("heard by nobody");
  }
}
