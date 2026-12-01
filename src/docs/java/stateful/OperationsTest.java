package stateful;

import static io.proptastic.Proptastic.any;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.steps;

import io.proptastic.Steps;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class OperationsTest {
  // snippet: stateful-operations
  static Steps<Accounts> theBank() {
    return steps(
            Accounts::new,
            any(Operation.class)
                .with(Operation.Deposit::to, StatefulBankTest.people())
                .with(Operation.Deposit::amount, StatefulBankTest.amounts())
                .with(Operation.Withdrawal::from, StatefulBankTest.people())
                .with(Operation.Withdrawal::amount, StatefulBankTest.amounts())
                .with(Operation.Transfer::from, StatefulBankTest.people())
                .with(Operation.Transfer::to, StatefulBankTest.people())
                .with(Operation.Transfer::amount, StatefulBankTest.amounts()),
            (accounts, operation) -> operation.applyTo(accounts))
        .invariant(
            "no balance goes below zero",
            accounts -> accounts.bank.balances().values().stream().allMatch(cents -> cents >= 0));
  }

  @Test
  @Tag("failing")
  void everyOperationKeepsTheBooks() {
    forAll(theBank()).check();
  }
  // end snippet
}
