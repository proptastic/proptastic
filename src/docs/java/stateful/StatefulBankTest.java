package stateful;

import static io.proptastic.Proptastic.elements;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.longs;
import static io.proptastic.Proptastic.step;
import static io.proptastic.Proptastic.steps;

import io.proptastic.Domain;
import io.proptastic.Steps;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class StatefulBankTest {
  // snippet: stateful-the-bank
  static Steps<Accounts> theBank() {
    return steps(Accounts::new)
        .step("deposit", people(), amounts(), Accounts::deposit)
        .step("withdraw", people(), amounts(), Accounts::withdraw)
        .step("transfer", people(), people(), amounts(), Accounts::transfer)
        .when(accounts -> accounts.bank.total() > 0)
        .invariant("money is conserved", Accounts::moneyIsConserved)
        .invariant("no balance goes below zero", Accounts::noneBelowZero);
  }

  // end snippet

  static Domain<String> people() {
    return elements("alice", "bob");
  }

  static Domain<Long> amounts() {
    return longs().atLeast(1).atMost(100);
  }

  // snippet: stateful-check
  @Test
  @Tag("failing")
  void theBankKeepsItsBooks() {
    forAll(theBank()).check();
  }

  // end snippet

  // snippet: stateful-pinned
  @Test
  @Tag("failing")
  void theBankKeepsItsBooksPinned() {
    forAll(theBank())
        .example(
            step("deposit", "alice", 1L),
            step("transfer", "alice", "bob", 1L),
            step("withdraw", "alice", 1L))
        .tries(0)
        .check();
  }
  // end snippet
}
