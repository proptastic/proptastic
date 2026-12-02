package concurrency;

import java.util.concurrent.locks.ReentrantLock;

/** The fix: a withdrawal holds the lock from its check to its take. */
public final class HeldAccount implements Account {
  private final ReentrantLock lock;
  private long balance;

  public HeldAccount(long balance) {
    this(balance, new ReentrantLock());
  }

  HeldAccount(long balance, ReentrantLock lock) {
    this.balance = balance;
    this.lock = lock;
  }

  // snippet: concurrency-fix
  @Override
  public boolean withdraw(long amount) {
    lock.lock();
    try {
      if (balance < amount) {
        return false;
      }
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
