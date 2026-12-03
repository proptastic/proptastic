package io.proptastic.races;

/** 2. Synchronized only: each method holds the monitor, a withdrawal checks then takes. */
public final class SyncAccount {
  private long balance = 100;

  public synchronized long balance() {
    return balance;
  }

  public synchronized void take(long amount) {
    balance -= amount;
  }

  public boolean withdraw(long amount) {
    if (balance() < amount) {
      return false;
    }
    take(amount);
    return true;
  }

  @Override
  public synchronized String toString() {
    return "balance " + balance;
  }
}
