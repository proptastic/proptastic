package stateful;

import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.handle;
import static io.proptastic.Proptastic.handles;
import static io.proptastic.Proptastic.step;
import static io.proptastic.Proptastic.steps;
import static stateful.StatefulBankTest.amounts;

import io.proptastic.Handles;
import io.proptastic.Steps;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class HandlesTest {
  // snippet: stateful-handles
  static Steps<Branch> theBank() {
    Handles<Long> accounts = handles("account");
    return steps(Branch::new)
        .step("open", branch -> accounts.keep(branch.bank.open()))
        .step("deposit", accounts, amounts(), Branch::deposit)
        .step("transfer", accounts, accounts, amounts(), Branch::transfer)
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

  // snippet: stateful-handles-check
  @Test
  @Tag("failing")
  void accountsOpenedAsNeededKeepTheBooks() {
    forAll(theBank()).check();
  }

  // end snippet

  // snippet: stateful-handles-pinned
  @Test
  @Tag("failing")
  void accountsOpenedAsNeededKeepTheBooksPinned() {
    forAll(theBank())
        .example(
            step("open"),
            step("deposit", handle("account", 1), 1L),
            step("transfer", handle("account", 1), handle("account", 1), 1L))
        .tries(0)
        .check();
  }
  // end snippet
}
