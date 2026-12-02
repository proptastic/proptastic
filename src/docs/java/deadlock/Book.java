package deadlock;

import java.util.concurrent.locks.ReentrantLock;

/** One book's position in a stock, its limit, and the lock that guards them. */
public final class Book {
  private final String name;
  private final long limit;
  private final ReentrantLock lock;
  private long position;

  public Book(String name, long start, long limit) {
    this(name, start, limit, new ReentrantLock());
  }

  /** A book guarded by {@code lock}: a test's, which proptastic schedules. */
  Book(String name, long start, long limit, ReentrantLock lock) {
    this.name = name;
    this.position = start;
    this.limit = limit;
    this.lock = lock;
  }

  // snippet: deadlock-book
  /** Runs {@code work} holding this book's lock, waiting for it if need be. */
  public void whileLocked(Runnable work) {
    lock.lock();
    try {
      work.run();
    } finally {
      lock.unlock();
    }
  }

  /** Moves {@code quantity} to {@code other}, if it fits within its limit. */
  public void giveTo(Book other, long quantity) {
    if (other.position + quantity <= other.limit) {
      position -= quantity;
      other.position += quantity;
    }
  }

  // end snippet

  public String name() {
    return name;
  }

  public long position() {
    return position;
  }

  public long limit() {
    return limit;
  }
}
