package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Steps taken on one thread before the threads start: drawn, shrunk into, printed and pinned. */
class FirstStepsTest {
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
  }

  /** An account that checks its balance, lets its lock go, then takes the amount. */
  static final class Account {
    private final ReentrantLock lock = lock("account");
    private long balance;

    void deposit(long amount) {
      lock.lock();
      try {
        balance += amount;
      } finally {
        lock.unlock();
      }
    }

    boolean withdraw(long amount) {
      boolean enough;
      lock.lock();
      try {
        enough = balance >= amount;
      } finally {
        lock.unlock();
      }
      if (enough) {
        lock.lock();
        try {
          balance -= amount;
        } finally {
          lock.unlock();
        }
      }
      return enough;
    }

    @Override
    public String toString() {
      return "balance " + balance;
    }
  }

  private static Steps<Account> anEmptyAccount() {
    return steps(Account::new)
        .step("deposit", longs().atLeast(1).atMost(100), Account::deposit)
        .step(
            "withdraw",
            longs().atLeast(1).atMost(100),
            (account, amount) -> record(account.withdraw(amount)));
  }

  /**
   * Whatever the seed, the deposit the race needs goes before the threads, by shrinking. One run in
   * about 12 finds the race, so 300 find it from any seed, where 100 miss it from one in 300.
   */
  @Test
  void aStepThatNeedntOverlapShrinksToBeforeTheThreads() {
    for (long each = 1; each <= 10; each++) {
      long seed = each;
      var message =
          assertThrows(
                  PropertyFailure.class,
                  () -> forAll(anEmptyAccount()).threads(2).tries(300).seed(seed).check())
              .getMessage();
      assertTrue(message.startsWith("no order of the threads' steps"), message);
      assertTrue(message.contains("  shrunk steps:\n    first\n    1. deposit("), message);
      assertTrue(message.contains("    thread 1 "), message);
      assertTrue(message.contains("first(step(\"deposit\", "), message);
    }
  }

  @Test
  void aPinStartsWithItsFirstSteps() {
    var message =
        assertThrows(
                PropertyFailure.class,
                () ->
                    forAll(anEmptyAccount())
                        .threads(2)
                        .example(
                            first(step("deposit", 100L)),
                            thread(step("withdraw", 60L)),
                            thread(step("withdraw", 60L)))
                        .tries(0)
                        .check())
            .getMessage();
    assertTrue(message.contains("failed on example 1 of 1"), message);
    assertTrue(message.contains("    first\n    1. deposit(100)\n    thread 1"), message);
  }

  @Test
  void aFirstStepsOwnFailureNamesIt() {
    var message =
        assertThrows(
                PropertyFailure.class,
                () ->
                    forAll(
                            steps(Account::new)
                                .step("open", account -> account.deposit(1))
                                .step(
                                    "refuse",
                                    account -> {
                                      throw new IllegalStateException("closed");
                                    }))
                        .threads(2)
                        .example(first(step("open"), step("refuse")), thread(), thread())
                        .tries(0)
                        .check())
            .getMessage();
    assertTrue(
        message.startsWith(
            "IllegalStateException: closed\nstep 2 of the first steps threw: refuse()"),
        message);
    assertTrue(message.endsWith("  steps:\n    first\n    1. open()\n    2. refuse()"), message);
  }

  /** Counters, each a lost update waiting to happen: it reads, lets its lock go, then writes. */
  static final class Counters {
    final List<int[]> made = new ArrayList<>();
    final ReentrantLock lock = lock("counters");

    int[] open() {
      var counter = new int[1];
      made.add(counter);
      return counter;
    }

    void add(int[] counter) {
      int seen;
      lock.lock();
      try {
        seen = counter[0];
      } finally {
        lock.unlock();
      }
      lock.lock();
      try {
        counter[0] = seen + 1;
      } finally {
        lock.unlock();
      }
    }

    @Override
    public String toString() {
      return made.stream()
          .map(counter -> String.valueOf(counter[0]))
          .collect(Collectors.joining(", "));
    }
  }

  /** A thread draws what the first steps kept, so a value the setup makes can be raced on. */
  @Test
  void stepsOnThreadsDrawTheHandlesTheFirstStepsKept() {
    Handles<int[]> counters = handles("counter");
    var message =
        assertThrows(
                PropertyFailure.class,
                () ->
                    forAll(
                            steps(Counters::new)
                                .step("open", state -> counters.keep(state.open()))
                                .step("add", counters, Counters::add))
                        .threads(2)
                        .seed(1)
                        .check())
            .getMessage();
    assertTrue(message.startsWith("no order of the threads' steps"), message);
    assertTrue(message.contains("    first\n    1. var counter1 = open()\n"), message);
    assertTrue(message.contains("1. add(counter1)"), message);
    assertTrue(
        message.contains(
            "        first(step(\"open\")),\n        thread(step(\"add\", handle(\"counter\", 1))),"),
        message);
  }

  /** On threads, a domain from the state sees the state the first steps left. */
  @Test
  void fromStateOnThreadsSeesTheFirstSteps() {
    forAll(
            steps(Account::new)
                .step("deposit", longs().atLeast(1).atMost(100), Account::deposit)
                .step(
                    "withdraw",
                    fromState(account -> longs().atLeast(0).atMost(account.balance)),
                    (account, amount) -> assertTrue(amount <= 100 * Threads.LONGEST)))
        .threads(2)
        .tries(50)
        .check();
  }

  /**
   * On threads, a step's precondition is checked on the state the first steps left before its
   * arguments: an empty account's withdraw draws nothing, so its domain needn't allow for one.
   */
  @Test
  void aDomainOnThreadsCanRelyOnItsPrecondition() {
    forAll(
            steps(Account::new)
                .step("deposit", longs().atLeast(1).atMost(100), Account::deposit)
                .step(
                    "withdraw",
                    fromState(account -> longs().atLeast(1).atMost(account.balance)),
                    (account, amount) -> assertTrue(amount >= 1))
                .when(account -> account.balance > 0))
        .threads(2)
        .tries(50)
        .check();
  }
}
