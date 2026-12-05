package stateful;

import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.fromState;
import static io.proptastic.Proptastic.longs;
import static io.proptastic.Proptastic.steps;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static stateful.StatefulBankTest.amounts;

import io.proptastic.Steps;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class FromStateTest {
  // snippet: stateful-from-state
  static Steps<Purse> aPurse() {
    return steps(Purse::new)
        .step("deposit", amounts(), Purse::deposit)
        .step(
            "withdraw",
            fromState(purse -> longs().atLeast(1).atMost(purse.balance())),
            FromStateTest::withdraw)
        .when(purse -> purse.balance() > 0);
  }

  /** A withdrawal the purse covers, which it must pay. */
  static void withdraw(Purse purse, long amount) {
    assertTrue(purse.withdraw(amount), "a covered withdrawal is paid");
  }

  // end snippet

  // snippet: stateful-from-state-check
  @Test
  @Tag("failing")
  void aWithdrawalThePurseCoversIsPaid() {
    forAll(aPurse()).check();
  }
  // end snippet
}
