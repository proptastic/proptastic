package concurrency;

import java.util.concurrent.locks.ReentrantLock;

/** The account as the guide inherits it: every read and write of the balance holds the lock. */
public final class SharedAccount implements Account {
  private final ReentrantLock lock;
  private long balance;

  public SharedAccount(long balance) {
    this(balance, new ReentrantLock());
  }

  /** An account guarded by {@code lock}: a test's, which proptastic schedules. */
  SharedAccount(long balance, ReentrantLock lock) {
    this.balance = balance;
    this.lock = lock;
  }

  // snippet: concurrency-account
  @Override
  public boolean withdraw(long amount) {
    if (!covers(amount)) {
      return false;
    }
    take(amount);
    return true;
  }

  private boolean covers(long amount) {
    lock.lock();
    try {
      return balance >= amount;
    } finally {
      lock.unlock();
    }
  }

  private void take(long amount) {
    lock.lock();
    try {
      balance -= amount;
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
