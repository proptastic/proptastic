package concurrency;

// snippet: concurrency-model
/** What an account should do, for one thread at a time. */
final class PlainAccount implements Account {
  private long balance;

  PlainAccount(long balance) {
    this.balance = balance;
  }

  @Override
  public void deposit(long amount) {
    balance += amount;
  }

  @Override
  public boolean withdraw(long amount) {
    if (balance < amount) {
      return false;
    }
    balance -= amount;
    return true;
  }

  @Override
  public long balance() {
    return balance;
  }
}
// end snippet
