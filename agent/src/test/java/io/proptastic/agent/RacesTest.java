package io.proptastic.agent;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.ThreadedProperty;
import io.proptastic.races.Counter;
import io.proptastic.races.HandleCounter;
import io.proptastic.races.Mailbox;
import io.proptastic.races.Minted;
import io.proptastic.races.Pacer;
import io.proptastic.races.Registry;
import io.proptastic.races.SyncAccount;
import io.proptastic.races.Tallies;
import io.proptastic.races.Tally;
import io.proptastic.races.Transfers;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/**
 * The test kit every rewriter must pass (decision 65): the races in {@code io.proptastic.races},
 * each written the plain way, with no proptastic in it, rewritten by the agent this test JVM runs
 * with. Each race is found, the same way twice, as its capture says; the correct code passes.
 */
class RacesTest {
  /** The failure {@code property} gives, the same on a second run, and as its capture says. */
  private static String found(String capture, ThreadedProperty<?> property) throws IOException {
    var first = assertThrows(AssertionError.class, property::check).getMessage();
    var second = assertThrows(AssertionError.class, property::check).getMessage();
    assertEquals(first, second, "a schedule is the same every run");
    Captures.check(capture, first);
    return first;
  }

  @Test
  void aLostUpdateIsFound() throws IOException {
    var said =
        found(
            "lost-update",
            // snippet: plain-counter-property
            forAll(steps(Counter::new).step("increment", Counter::increment))
                .threads(2)
                // end snippet
                .seed(1));
    assertThat(said).contains("paused before it writes Counter.count");
  }

  @Test
  void aClassGuardedOnlyBySynchronizedIsFound() throws IOException {
    var said =
        found(
            "synchronized-only",
            forAll(
                    steps(SyncAccount::new)
                        .step(
                            "withdraw",
                            longs().atLeast(1).atMost(100),
                            (account, amount) -> record(account.withdraw(amount))))
                .threads(2)
                .seed(1));
    assertThat(said).contains("monitor of SyncAccount");
  }

  @Test
  void aMissingLockIsFound() throws IOException {
    found(
        "missing-lock",
        forAll(
                steps(Tally::new)
                    .step("add", longs().atLeast(1).atMost(9), Tally::add)
                    .step("addUnlocked", longs().atLeast(1).atMost(9), Tally::addUnlocked))
            .threads(2)
            .seed(1));
  }

  @Test
  void aDeadlockThroughSynchronizedNamesTheFieldsMonitors() throws IOException {
    var said =
        found(
            "deadlock",
            forAll(steps(Transfers::new).step("move", booleans(), Transfers::move))
                .threads(2)
                .seed(1));
    assertThat(said)
        .contains("deadlock: thread")
        .contains("monitor of Transfers.london")
        .contains("monitor of Transfers.newYork");
  }

  @Test
  void aCheckThenPutOnAConcurrentMapIsFound() throws IOException {
    var said =
        found(
            "check-then-put",
            forAll(
                    steps(Registry::new)
                        .step(
                            "register",
                            elements("ada", "alan"),
                            (registry, name) -> record(registry.register(name))))
                .threads(2)
                .seed(1));
    assertThat(said).contains("calls ConcurrentHashMap.put");
  }

  @Test
  void aWaitCheckedOnceInsteadOfInALoopIsFound() throws IOException {
    found(
        "wait-once",
        forAll(
                steps(() -> new Mailbox(true))
                    .step(
                        "relay",
                        elements("a", "b", "c"),
                        (mailbox, letter) -> record(mailbox.relay(letter))))
            .threads(2)
            .seed(1));
  }

  @Test
  void aLostUpdateThroughAVarHandleIsFound() throws IOException {
    var said =
        found(
            "var-handle",
            forAll(steps(HandleCounter::new).step("increment", HandleCounter::increment))
                .threads(2)
                .seed(1));
    assertThat(said).contains("paused before it calls VarHandle.setVolatile");
  }

  @Test
  void aLostUpdateOnAnArrayElementIsFound() throws IOException {
    var said =
        found(
            "array-element",
            forAll(steps(Tallies::new).step("increment", Tallies::increment)).threads(2).seed(1));
    assertThat(said).contains("paused before it writes an element of int[]");
  }

  @Test
  void aCompareAndSetLoopThroughAVarHandlePasses() {
    forAll(steps(HandleCounter::new).step("increment", HandleCounter::incrementByCompareAndSet))
        .threads(2)
        .seed(1)
        .check();
  }

  @Test
  void aPassSaysOnceThatAHiddenClassWasDefined() {
    var minting = forAll(steps(Minted::new).step("mint", Minted::mint)).threads(2).tries(5).seed(1);
    var said = printed(minting::check);
    assertThat(said)
        .contains(
            "\n! Minted.mint defines a hidden class, which the agent can't rewrite:"
                + " a race there can be missed");
    assertThat(printed(minting::check)).doesNotContain("hidden class");
  }

  /** What {@code run} prints. */
  private static String printed(Runnable run) {
    var printed = new ByteArrayOutputStream();
    var before = System.out;
    System.setOut(new PrintStream(printed, true, StandardCharsets.UTF_8));
    try {
      run.run();
    } finally {
      System.setOut(before);
    }
    return printed.toString(StandardCharsets.UTF_8);
  }

  @Test
  void codeThatWaitsAndNotifiesAsItShouldPasses() {
    forAll(
            steps(() -> new Mailbox(false))
                .step(
                    "relay",
                    elements("a", "b", "c"),
                    (mailbox, letter) -> record(mailbox.relay(letter))))
        .threads(2)
        .seed(1)
        .check();
  }

  @Test
  void aTimedWaitNothingEndsButItsTimeIsNoDeadlock() {
    // a real wait is polled each millisecond for its turn: few tries keep it quick
    forAll(steps(Pacer::new).step("beat", Pacer::beat)).threads(2).tries(20).seed(1).check();
  }

  @Test
  void aLockedTallyPasses() {
    forAll(steps(Tally::new).step("add", longs().atLeast(1).atMost(9), Tally::add))
        .threads(2)
        .seed(1)
        .check();
  }
}
