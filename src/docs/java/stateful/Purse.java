package stateful;

// snippet: stateful-purse
/**
 * A purse that refuses a withdrawal of everything in it: it checks
 * {@code amount >= balance} where it means {@code amount > balance}.
 */
final class Purse {
  private long balance;

  void deposit(long amount) {
    balance += amount;
  }

  boolean withdraw(long amount) {
    if (amount >= balance) {
      return false;
    }
    balance -= amount;
    return true;
  }

  long balance() {
    return balance;
  }
}
// end snippet
