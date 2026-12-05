package stateful;

import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.handles;
import static io.proptastic.Proptastic.step;
import static stateful.BranchingStep.account;
import static stateful.BranchingStep.deposit;
import static stateful.BranchingStep.open;
import static stateful.BranchingStep.transfer;
import static stateful.StatefulBankTest.amounts;

import io.proptastic.Handles;
import io.proptastic.Steps;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class BuiltHandlesTest {
  // snippet: stateful-handles-built
  static Steps<Branch> theBank() {
    Handles<Long> accounts = handles("account");
    return BranchingSteps.steps(Branch::new)
        .open()
        .deposit(amounts())
        .transfer(amounts())
        .step(
            "close",
            accounts,
            (branch, account) -> {
              branch.close(account);
              accounts.drop(account);
            })
        .invariant("money is conserved", Branch::moneyIsConserved);
  }

  // end snippet

  @Test
  @Tag("failing")
  void accountsOpenedAsNeededKeepTheBooks() {
    forAll(theBank()).check();
  }

  // snippet: stateful-handles-built-pinned
  @Test
  @Tag("failing")
  void accountsOpenedAsNeededKeepTheBooksPinned() {
    forAll(theBank())
        .example(
            open(), // pasted from the failure, as it printed it
            deposit(account(1), 1L),
            transfer(account(1), account(1), 1L))
        .tries(0)
        .check();
  }

  // end snippet

  // snippet: stateful-handles-by-name
  @Test
  @Tag("failing")
  void aStepByNameTakesTheSameReference() {
    forAll(theBank())
        .example(
            open(),
            deposit(account(1), 1L),
            open(),
            step("close", account(2)),
            transfer(account(1), account(1), 1L))
        .tries(0)
        .check();
  }
  // end snippet
}
