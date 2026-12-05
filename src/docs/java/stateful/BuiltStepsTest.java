package stateful;

import static io.proptastic.Proptastic.forAll;
import static stateful.BankingStep.deposit;
import static stateful.BankingStep.transfer;
import static stateful.BankingStep.withdraw;
import static stateful.StatefulBankTest.amounts;
import static stateful.StatefulBankTest.people;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class BuiltStepsTest {
  // snippet: stateful-built
  static BankingSteps<Accounts> theBank() {
    return BankingSteps.steps(Accounts::new)
        .deposit(people(), amounts())
        .withdraw(people(), amounts())
        .transfer(people(), people(), amounts())
        .when(accounts -> accounts.bank.total() > 0)
        .invariant("money is conserved", Accounts::moneyIsConserved)
        .invariant("no balance goes below zero", Accounts::noneBelowZero);
  }

  // end snippet

  @Test
  @Tag("failing")
  void theBankKeepsItsBooks() {
    forAll(theBank()).check();
  }

  // snippet: stateful-built-pinned
  @Test
  @Tag("failing")
  void theBankKeepsItsBooksPinned() {
    forAll(theBank())
        .example(
            deposit("bob", 1L), // pasted from the failure, as it printed it
            transfer("bob", "alice", 1L),
            withdraw("alice", 1L))
        .tries(0)
        .check();
  }
  // end snippet
}
