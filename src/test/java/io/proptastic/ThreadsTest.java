package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.Guides;
import io.proptastic.core.Pins;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Setting;
import io.proptastic.core.Settings;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.locks.ReentrantLock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Steps on threads: the schedules tried, what fails, what a failure says, and that it repeats. */
class ThreadsTest {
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

  private static Steps<Account> aCheckThenAct() {
    return steps(() -> new Account(100, lock("account")))
        .step(
            "withdraw",
            longs().atLeast(1).atMost(100),
            (account, amount) -> record(account.withdrawInTwo(amount)));
  }

  @Test
  void anAccountThatHoldsItsLockPasses() {
    forAll(anAccount()).threads(2).seed(1).tries(30).check();
  }

  /** What {@code property} printed while it ran. */
  private static String printed(Runnable property) {
    var was = System.out;
    var bytes = new java.io.ByteArrayOutputStream();
    System.setOut(new java.io.PrintStream(bytes, true, java.nio.charset.StandardCharsets.UTF_8));
    try {
      property.run();
    } finally {
      System.setOut(was);
    }
    return bytes.toString(java.nio.charset.StandardCharsets.UTF_8);
  }

  @Test
  void aPassSaysWhatItSearchedAndHowSure() {
    var steps =
        anAccount().invariant("never overdrawn", account -> !account.toString().contains("-"));
    // The guide's line is printed once a run, after whichever pass comes first; HowSureTest holds
    // it. Pointed to already here, so this claim reads the same in whatever order tests run.
    Guides.once(Guides.HOW_SURE);
    var claim = printed(() -> forAll(steps).threads(2).seed(1).tries(30).check());
    assertTrue(
        claim.matches(
            "passed on 2 threads, 30 runs \\(every schedule with up to 2 preemptions: [\\d,]+\\)"
                + " · no deadlock · held \"never overdrawn\""
                + " · each fits an order of its steps, one at a time\n"
                + "  how sure: 0 of 30 runs failed, so under 9.6% of runs drawn this way fail it"
                + " \\(95% confidence\\)\n"),
        claim);
  }

  @Test
  void aPinnedPassClaimsNoMoreThanItsExample() {
    var claim =
        printed(
            () ->
                forAll(anAccount())
                    .threads(2)
                    .example(thread(step("withdraw", 60L)), thread(step("withdraw", 60L)))
                    .tries(0)
                    .check());
    assertTrue(
        claim.startsWith("passed on 2 threads, 1 run (every schedule with up to 2 preemptions: "),
        claim);
    assertFalse(claim.contains("how sure"), claim);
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

  /** A lock taken and let go, again and again: many points, so many schedules. */
  static final class Busy {
    private final ReentrantLock lock = lock("busy");

    void churn() {
      for (int i = 0; i < 10; i++) {
        lock.lock();
        try {
          // a point where proptastic may switch threads
        } finally {
          lock.unlock();
        }
      }
    }

    @Override
    public String toString() {
      return "busy";
    }
  }

  @Test
  void aRunPastTheCapClaimsOnlyTheBoundsItFinished() {
    var churn = step("churn");
    var claim =
        printed(
            () ->
                forAll(steps(Busy::new).step("churn", Busy::churn))
                    .threads(2)
                    .example(thread(churn, churn, churn), thread(churn, churn, churn))
                    .tries(0)
                    .check());
    assertTrue(claim.startsWith("passed on 2 threads, 1 run (every schedule with up to 1 "), claim);
  }

  @Test
  void checkThenActIsFoundAndShrunkToTwoWithdrawals() {
    var failure =
        assertThrows(
            PropertyFailure.class,
            () -> forAll(aCheckThenAct()).threads(2).seed(1).tries(30).check());
    var message = failure.getMessage();
    assertTrue(
        message.startsWith("no order of the threads' steps, one at a time, gives what they saw\n"),
        message);
    assertTrue(message.contains("\n  shrunk steps:\n    thread 1"), message);
    assertTrue(message.contains("thread 2"), message);
    assertTrue(message.contains("→ true"), message);
    assertTrue(message.contains("thread(step(\"withdraw\", "), message);
    assertFalse(message.contains("2. withdraw"), message);
  }

  @Test
  void aSeedGivesTheSameReportEveryTime() {
    var first = failureOf(() -> forAll(aCheckThenAct()).threads(2).seed(7).tries(30).check());
    for (int again = 0; again < 4; again++) {
      assertEquals(
          first, failureOf(() -> forAll(aCheckThenAct()).threads(2).seed(7).tries(30).check()));
    }
  }

  /**
   * As mutastic runs a property against a mutant (contract decision 25): the seed from outside,
   * events off. Every run of the same mutant must say the same, or mutastic's verdict would be
   * luck.
   */
  @Test
  void aMutantsRunRepeatsExactly() {
    System.setProperty(Settings.SEED, "0x5eed");
    System.setProperty(Setting.EVENTS.property(), "false");
    var first = failureOf(() -> forAll(aCheckThenAct()).threads(2).check());
    for (int again = 0; again < 4; again++) {
      assertEquals(first, failureOf(() -> forAll(aCheckThenAct()).threads(2).check()));
    }
  }

  private static String failureOf(org.junit.jupiter.api.function.Executable run) {
    return assertThrows(PropertyFailure.class, run).getMessage();
  }

  @Test
  void aPinnedExampleTriesEveryScheduleAndPrintsTheInterleaving() {
    var message =
        failureOf(
            () ->
                forAll(aCheckThenAct())
                    .threads(2)
                    .example(thread(step("withdraw", 60L)), thread(step("withdraw", 60L)))
                    .tries(0)
                    .check());
    assertEquals(
        """
        no order of the threads' steps, one at a time, gives what they saw
          they saw:       thread 1: withdraw(60) → true
                          thread 2: withdraw(60) → true
          one at a time:  withdraw(60) → true, then withdraw(60) → false
          thread 1's withdraw(60) → true began before thread 2's withdraw(60) and ended after it

        aPinnedExampleTriesEveryScheduleAndPrintsTheInterleaving failed on example 1 of 1
          steps:
            thread 1                                thread 2
            1. withdraw(60)
                 locks and unlocks "account"
                 paused before it takes "account"
                                                    1. withdraw(60)
                                                         locks and unlocks "account"
                                                         locks and unlocks
                                                       → true
                 locks and unlocks
               → true""",
        message.strip());
  }

  /**
   * SharedAccountTest's race, as the concurrency guide shows it: what each thread saw, every order
   * one at a time that was tried and where it stopped, and the step that began before the other and
   * ended after it.
   */
  @Test
  void aRaceSaysWhatEachThreadSawEveryOrderTriedAndWhichStepsOverlapped() {
    var message =
        failureOf(
            () ->
                forAll(aCheckThenAct())
                    .threads(2)
                    .example(thread(step("withdraw", 1L)), thread(step("withdraw", 100L)))
                    .tries(0)
                    .check());
    assertTrue(
        message.startsWith(
            """
            no order of the threads' steps, one at a time, gives what they saw
              they saw:       thread 1: withdraw(1) → true
                              thread 2: withdraw(100) → true
              one at a time:  withdraw(100) → true, then withdraw(1) → false
                              withdraw(1) → true,   then withdraw(100) → false
              thread 1's withdraw(1) → true began before thread 2's withdraw(100) and ended after it

            """),
        message);
  }

  /**
   * A tally whose count is read and written under separate holds of its lock, each step recording
   * the count it left; with no {@code toString}, no order's state is cached, so every order is
   * tried.
   */
  static final class Tally {
    private final ReentrantLock lock = lock("tally");
    private int count;

    void add() {
      int read;
      lock.lock();
      try {
        read = count;
      } finally {
        lock.unlock();
      }
      lock.lock();
      try {
        count = read + 1;
      } finally {
        lock.unlock();
      }
      record(read + 1);
    }
  }

  @Test
  void manyOrdersTriedShowTheFurthestAndCountTheRest() {
    var add = step("add");
    var message =
        failureOf(
            () ->
                forAll(steps(Tally::new).step("add", Tally::add))
                    .threads(3)
                    .example(thread(add), thread(add), thread(add, add, add, add, add))
                    .tries(0)
                    .check());
    assertTrue(
        message.startsWith(
            """
            no order of the threads' steps, one at a time, gives what they saw
              they saw:       thread 1: add() → 1
                              thread 2: add() → 2
                              thread 3: add() → 2, add() → 3, add() → 4, add() → 5, add() → 6
              one at a time:  add() → 1, then add() → 2, then add() → 3, then add() → 4, then add() → 5,
                                then add() → 6, then add() → 7
                              add() → 1, then add() → 2, then add() → 3, then add() → 4, then add() → 5,
                                then add() → 6
                              add() → 1, then add() → 2, then add() → 3, then add() → 4, then add() → 5
                              add() → 1, then add() → 2, then add() → 3, then add() → 4
                              1 more order tried, none further
              thread 2's add() → 2 began before thread 3's add() (step 1) and ended after it

            """),
        message);
  }

  /** Two books, each guarded by a lock of its own. */
  static final class Books {
    final ReentrantLock london = lock("London");
    final ReentrantLock newYork = lock("NewYork");

    ReentrantLock of(String book) {
      return book.equals("London") ? london : newYork;
    }

    /** Locks the two books in the order given: two moves the opposite way deadlock. */
    void move(String from, String to) {
      of(from).lock();
      try {
        of(to).lock();
        try {
          // both held: the move itself would go here
        } finally {
          of(to).unlock();
        }
      } finally {
        of(from).unlock();
      }
    }
  }

  @Test
  void aDeadlockIsNamedLockByLock() {
    var books = elements("London", "NewYork");
    var message =
        failureOf(
            () ->
                forAll(steps(Books::new).step("move", books, books, Books::move))
                    .threads(2)
                    .seed(1)
                    .tries(50)
                    .check());
    assertTrue(
        message.startsWith(
            "deadlock: thread 1 holds \"London\", waits for \"NewYork\"; thread 2 holds"
                + " \"NewYork\", waits for \"London\"\n"),
        message);
    assertTrue(message.contains("waits for \"London\""), message);
    assertTrue(
        message.contains(
            "thread(step(\"move\", \"London\", \"NewYork\")), thread(step(\"move\", \"NewYork\","
                + " \"London\"))"),
        message);
    assertTrue(message.contains(")\n    // typed pins come from @StepBuilder"), message);
  }

  /** A count whose increment reads and writes under separate holds of its lock. */
  static final class Count {
    private final ReentrantLock lock = lock("count");
    private int value;

    void increment() {
      int read;
      lock.lock();
      try {
        read = value;
      } finally {
        lock.unlock();
      }
      lock.lock();
      try {
        value = read + 1;
      } finally {
        lock.unlock();
      }
    }

    @Override
    public String toString() {
      return "count " + value;
    }
  }

  @Test
  void aLostUpdateShowsInTheStateEvenWithNoAnswers() {
    var message =
        failureOf(
            () ->
                forAll(steps(Count::new).step("increment", Count::increment))
                    .threads(2)
                    .seed(1)
                    .check());
    assertTrue(
        message.startsWith(
            """
            no order of the threads' steps, one at a time, gives what they saw
              they saw:          thread 1: increment()
                                 thread 2: increment()
              one at a time:     increment(), then increment(), and the state ends as count 2
              the threads left:  count 1
              thread 1's increment() began before thread 2's increment() and ended after it"""),
        message);
  }

  @Test
  void anInvariantIsCheckedAfterTheThreadsSteps() {
    var message =
        failureOf(
            () ->
                forAll(
                        aCheckThenAct()
                            .invariant(
                                "no overdraft", account -> !account.toString().contains("-")))
                    .threads(2)
                    .seed(1)
                    .tries(30)
                    .check());
    assertTrue(
        message.startsWith("invariant \"no overdraft\" broke after the threads' steps\n"), message);
  }

  @Test
  void aStepsOwnFailureNamesItsThread() {
    var message =
        failureOf(
            () ->
                forAll(
                        steps(() -> new Account(100, lock("account")))
                            .step(
                                "withdraw",
                                longs().atLeast(1).atMost(100),
                                (account, amount) -> assertTrue(amount < 50, "too much")))
                    .threads(2)
                    .example(thread(), thread(step("withdraw", 60L)))
                    .tries(0)
                    .check());
    assertTrue(
        message.startsWith(
            "too much ==> expected: <true> but was: <false>\nstep 1 of thread 2 failed: withdraw(60)"),
        message);
  }

  @Test
  void aThreadStuckWhereProptasticCantSeeFailsSayingSo() {
    Schedule.stuckAfter = Duration.ofMillis(300);
    // each stuck run leaves its thread waiting for ever: one is enough
    System.setProperty(Settings.SHRINK, "false");
    var message =
        failureOf(
            () ->
                forAll(steps(Count::new).step("wait", count -> Thread.sleep(60_000)))
                    .threads(2)
                    .example(thread(step("wait")), thread())
                    .tries(0)
                    .check());
    assertTrue(
        message.startsWith("thread 1 didn't come back to proptastic in 300 ms: it's waiting"),
        message);
  }

  @Test
  void aThreadBlockedInAConcurrentCallProptasticDoesntScheduleIsSaidToBe() {
    Schedule.stuckAfter = Duration.ofMillis(300);
    // each stuck run leaves its thread waiting for ever: one is enough
    System.setProperty(Settings.SHRINK, "false");
    var message =
        failureOf(
            () ->
                forAll(steps(Count::new).step("wait", count -> new CountDownLatch(1).await()))
                    .threads(2)
                    .example(thread(step("wait")), thread())
                    .tries(0)
                    .check());
    assertTrue(
        message.startsWith(
            "thread 1 is blocked in CountDownLatch.await, which proptastic doesn't schedule: it"
                + " runs one thread at a time, so the thread that would let this one go on can't"
                + " run. That's proptastic's limit, not a deadlock it found in the code"),
        message);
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

  /** Steps as a step builder generates them: {@code step} pinned by {@code type}'s method. */
  private static <S> Steps<S> generated(
      java.util.function.Supplier<S> start, String type, String step) {
    return new Steps<>(start, new Pins("bank." + type, Set.of(step), Set.of()));
  }

  @Test
  void aDeadlockOfGeneratedStepsPinsThemTyped() {
    var books = elements("London", "NewYork");
    var message =
        failureOf(
            () ->
                forAll(
                        generated(Books::new, "BooksStep", "move")
                            .step("move", books, books, Books::move))
                    .threads(2)
                    .seed(1)
                    .tries(50)
                    .check());
    assertTrue(message.startsWith("deadlock: "), message);
    assertTrue(message.contains("thread(move(\"London\", \"NewYork\"))"), message);
    assertTrue(message.contains("thread(move(\"NewYork\", \"London\"))"), message);
    assertTrue(message.contains("// import static bank.BooksStep.*"), message);
    assertFalse(message.contains("typed pins come from"), message);
  }

  @Test
  void answersThatFitNoOrderPinGeneratedStepsTyped() {
    var message =
        failureOf(
            () ->
                forAll(
                        generated(
                                () -> new Account(100, lock("account")), "AccountStep", "withdraw")
                            .step(
                                "withdraw",
                                longs().atLeast(1).atMost(100),
                                (account, amount) -> record(account.withdrawInTwo(amount))))
                    .threads(2)
                    .seed(1)
                    .tries(30)
                    .check());
    assertTrue(message.startsWith("no order of the threads' steps"), message);
    assertTrue(message.contains("thread(withdraw("), message);
    assertTrue(message.contains("// import static bank.AccountStep.*"), message);
    assertFalse(message.contains("step(\"withdraw\""), message);
  }

  @Test
  void aBrokenInvariantPinsGeneratedStepsTyped() {
    var message =
        failureOf(
            () ->
                forAll(
                        generated(Count::new, "CountStep", "increment")
                            .step("increment", Count::increment)
                            .invariant("counts every increment", count -> count.value != 1))
                    .threads(2)
                    .seed(1)
                    .check());
    assertTrue(message.startsWith("invariant \"counts every increment\" broke"), message);
    assertTrue(message.contains("first(increment())"), message);
    assertTrue(message.contains("// import static bank.CountStep.*"), message);
  }

  /**
   * Whatever the seed: seed 1 once reported two increments on one thread as "no order", as the
   * second hid from the end state the invariant the first broke, and shrinking kept that bug. One
   * increment breaks it, so it shrinks to that one, before the threads.
   */
  @Test
  void anInvariantOneStepBreaksIsReportedAsItsOwn() {
    for (long each = 1; each <= 20; each++) {
      long seed = each;
      var message =
          failureOf(
              () ->
                  forAll(
                          generated(Count::new, "CountStep", "increment")
                              .step("increment", Count::increment)
                              .invariant("counts every increment", count -> count.value != 1))
                      .threads(2)
                      .seed(seed)
                      .check());
      assertTrue(
          message.startsWith(
              "invariant \"counts every increment\" broke after step 1 of the first steps"),
          message);
      assertTrue(message.contains("    first\n    1. increment()\n  pin it:"), message);
    }
  }
}
