package cheatsheet;

import java.util.concurrent.locks.ReentrantLock;

/** A counter that reads and writes under its lock, but lets it go in between. */
final class Counter {
  private final ReentrantLock lock;
  private long count;

  Counter(ReentrantLock lock) {
    this.lock = lock;
  }

  /** The next number: one more than the last. */
  long next() {
    long seen = read();
    write(seen + 1);
    return seen + 1;
  }

  private long read() {
    lock.lock();
    try {
      return count;
    } finally {
      lock.unlock();
    }
  }

  private void write(long value) {
    lock.lock();
    try {
      count = value;
    } finally {
      lock.unlock();
    }
  }
}
