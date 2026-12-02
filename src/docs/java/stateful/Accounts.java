package stateful;

import java.util.stream.Collectors;

// snippet: stateful-accounts
/** The bank under test, and what each balance should be. */
final class Accounts implements Banking {
  final LeakyBank bank = new LeakyBank();
  final Ledger model = new Ledger();

  @Override
  public void deposit(String to, long amount) {
    bank.deposit(to, amount);
    model.deposit(to, amount);
  }

  @Override
  public void withdraw(String from, long amount) {
    bank.withdraw(from, amount);
    model.withdraw(from, amount);
  }

  @Override
  public void transfer(String from, String to, long amount) {
    bank.transfer(from, to, amount);
    model.transfer(from, to, amount);
  }

  /** Whether the bank holds as much money as the model says. */
  boolean moneyIsConserved() {
    return bank.total() == model.total();
  }

  /** Whether every balance in the bank is zero or more. */
  boolean noneBelowZero() {
    return bank.balances().values().stream().allMatch(cents -> cents >= 0);
  }

  /**
   * The bank's balances, {@code alice = -1, bob = 1}: what a failure
   * shows after its last step.
   */
  @Override
  public String toString() {
    return bank.balances().entrySet().stream()
        .map(account -> account.getKey() + " = " + account.getValue())
        .collect(Collectors.joining(", "));
  }
}
// end snippet
