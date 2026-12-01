package stateful;

import java.util.stream.Collectors;

// snippet: stateful-accounts
/** The bank under test, and what each balance should be. */
final class Accounts {
  final LeakyBank bank = new LeakyBank();
  final Ledger model = new Ledger();

  void deposit(String to, long amount) {
    bank.deposit(to, amount);
    model.deposit(to, amount);
  }

  void withdraw(String from, long amount) {
    bank.withdraw(from, amount);
    model.withdraw(from, amount);
  }

  void transfer(String from, String to, long amount) {
    bank.transfer(from, to, amount);
    model.transfer(from, to, amount);
  }

  /** The bank's balances, {@code alice = -1, bob = 1}: what a failure shows after its last step. */
  @Override
  public String toString() {
    return bank.balances().entrySet().stream()
        .map(account -> account.getKey() + " = " + account.getValue())
        .collect(Collectors.joining(", "));
  }
}
// end snippet
