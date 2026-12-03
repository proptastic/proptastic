package io.proptastic.races;

import java.util.concurrent.locks.ReentrantLock;

/** 3. A missing lock: add holds the class's own lock, addTwice forgets it. */
public final class Tally {
  private final ReentrantLock lock = new ReentrantLock();
  private long total;

  public void add(long amount) {
    lock.lock();
    try {
      total += amount;
    } finally {
      lock.unlock();
    }
  }

  public void addUnlocked(long amount) {
    total += amount;
  }

  @Override
  public String toString() {
    return "total " + total;
  }
}
