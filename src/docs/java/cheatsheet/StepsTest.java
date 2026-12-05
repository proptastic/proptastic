package cheatsheet;

import static cheatsheet.BankingStep.account;
import static cheatsheet.BankingStep.open;
import static cheatsheet.BankingStep.withdraw;
import static io.proptastic.Proptastic.*;

import io.proptastic.Domain;
import io.proptastic.Handles;
import io.proptastic.Steps;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/cheatsheet.mdx: steps by hand, steps from an interface, and steps on threads. */
class StepsTest {
  static Domain<Long> amounts() {
    return longs().atLeast(1).atMost(100);
  }

  // snippet: cheatsheet-steps
  static Steps<Bank> byHand() {
    Handles<Long> accounts = handles("account");
    return steps(Bank::new)
        .step("open", bank -> accounts.keep(bank.open()))
        .step("deposit", accounts, amounts(), Bank::deposit)
        .step("withdraw", accounts, amounts(), Bank::withdraw)
        .invariant("never below zero", Bank::noneBelowZero);
  }

  // end snippet

  // snippet: cheatsheet-built-steps
  static Steps<Bank> built() {
    return BankingSteps.steps(Bank::new)
        .open()
        .deposit(amounts())
        .withdraw(amounts())
        .invariant("never below zero", Bank::noneBelowZero);
  }

  // end snippet

  @Tag("failing")
  // snippet: cheatsheet-built-check
  @Test
  void theBankKeepsItsBooks() {
    forAll(built()).check();
  }

  // end snippet

  @Tag("failing")
  @Test
  void byHandKeepsItsBooks() {
    forAll(byHand()).check();
  }

  @Tag("failing")
  @Test
  void theBankKeepsItsBooksPinned() {
    // snippet: cheatsheet-built-pinned
    forAll(built())
        .example(open(), withdraw(account(1), 1L)) // pasted
        .check();
    // end snippet
  }

  // snippet: cheatsheet-threads
  static Steps<Counter> aCounter() {
    return steps(() -> new Counter(lock("counter")))
        .step("next", counter -> record(counter.next()));
  }

  // end snippet

  @Tag("failing")
  // snippet: cheatsheet-threads-check
  @Test
  void eachNextIsNew() {
    forAll(aCounter()).threads(2).check();
  }
  // end snippet
}
