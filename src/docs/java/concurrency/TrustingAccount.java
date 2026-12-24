package concurrency;

import java.util.concurrent.locks.ReentrantLock;

/** An account that never checks: a withdrawal is always paid. */
final class TrustingAccount implements Account {
  private final ReentrantLock lock;
  private long balance;

  TrustingAccount(long balance, ReentrantLock lock) {
    this.balance = balance;
    this.lock = lock;
  }

  // snippet: concurrency-trusting
  @Override
  public boolean withdraw(long amount) {
    lock.lock();
    try {
      balance -= amount;
      return true;
    } finally {
      lock.unlock();
    }
  }

  // end snippet

  @Override
  public void deposit(long amount) {
    lock.lock();
    try {
      balance += amount;
    } finally {
      lock.unlock();
    }
  }

  @Override
  public long balance() {
    lock.lock();
    try {
      return balance;
    } finally {
      lock.unlock();
    }
  }
}
