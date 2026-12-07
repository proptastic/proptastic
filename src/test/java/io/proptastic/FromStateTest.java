package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A step's argument from a domain the state gives, as the run reaches the step. */
class FromStateTest {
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

  /** A balance, and how many withdrawals it couldn't cover. */
  static final class Account {
    long balance;
    int overdrawn;

    void withdraw(long amount) {
      if (amount > balance) {
        overdrawn++;
      }
      balance -= amount;
    }
  }

  private static Steps<Account> account() {
    return steps(Account::new)
        .step(
            "deposit",
            longs().atLeast(1).atMost(100),
            (account, amount) -> account.balance += amount)
        .step(
            "withdraw",
            fromState(account -> longs().atLeast(1).atMost(account.balance)),
            Account::withdraw)
        .when(account -> account.balance > 0)
        .invariant("never overdrawn", account -> account.overdrawn == 0);
  }

  @Test
  void everyAmountDrawnIsOneTheStateAllows() {
    forAll(account()).tries(300).check();
  }

  @Test
  void theArgumentShrinksAsAnyDrawDoes() {
    var withdrawals =
        steps(Account::new)
            .step(
                "deposit",
                longs().atLeast(1).atMost(100),
                (account, amount) -> account.balance += amount)
            .step(
                "withdraw",
                fromState(account -> longs().atLeast(1).atMost(account.balance)),
                (account, amount) -> {
                  account.withdraw(amount);
                  if (amount > 1) {
                    throw new AssertionError("only 1 at a time");
                  }
                })
            .when(account -> account.balance > 0);
    var message =
        assertThrows(PropertyFailure.class, () -> forAll(withdrawals).seed(1).check()).getMessage();
    assertTrue(message.contains("    1. deposit(2)\n    2. withdraw(2)"), message);
  }

  @Test
  void aPinnedArgumentIsTakenAsWritten() {
    var message =
        assertThrows(
                PropertyFailure.class,
                () ->
                    forAll(
                            steps(Account::new)
                                .step(
                                    "withdraw",
                                    fromState(account -> longs().atLeast(0).atMost(5)),
                                    Account::withdraw)
                                .invariant("never overdrawn", account -> account.overdrawn == 0))
                        .example(step("withdraw", 3L))
                        .tries(0)
                        .check())
            .getMessage();
    assertTrue(message.startsWith("invariant \"never overdrawn\" broke after step 1: withdraw(3)"));
  }

  /**
   * Decision 167: a try draws its steps as it takes them, on the one state it starts, so it makes
   * one state a try, and a service made outside {@code start} sees each step once.
   */
  @Test
  void aTryTakesEachStepOnce() {
    var starts = new AtomicInteger();
    var steps =
        steps(
                () -> {
                  starts.incrementAndGet();
                  return new Account();
                })
            .step(
                "deposit",
                longs().atLeast(1).atMost(100),
                (account, amount) -> account.balance += amount)
            .step(
                "withdraw",
                fromState(account -> longs().atLeast(1).atMost(account.balance)),
                Account::withdraw)
            .when(account -> account.balance > 0);
    forAll(steps).tries(50).allow("nondeterministic", "counts its checks").check();
    assertEquals(50, starts.get());
  }
}
