package concurrency;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AccountTest {
  // snippet: concurrency-tests
  @Test
  void aWithdrawalTheBalanceCoversIsTaken() {
    var account = new SharedAccount(100);
    assertTrue(account.withdraw(60));
    assertEquals(40, account.balance());
  }

  @Test
  void aWithdrawalPastTheBalanceIsRefused() {
    var account = new SharedAccount(100);
    assertTrue(account.withdraw(60));
    assertFalse(account.withdraw(60));
    assertEquals(40, account.balance());
  }
  // end snippet
}
