package concurrency;

/** What the account's callers use, from any thread. */
public interface Account {
  /** Pays in {@code amount}. */
  void deposit(long amount);

  /** Takes {@code amount} out if the balance covers it: whether it did. */
  boolean withdraw(long amount);

  /** What's in the account. */
  long balance();
}
