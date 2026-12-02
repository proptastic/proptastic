package deadlock;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;

/**
 * TLC's trace, forced on real threads: a worker that has taken its first lock waits until the
 * other worker has taken one too, or is waiting for one. With locks taken in different orders
 * that's the deadlock, every time; with one order, the second worker waits for the first, which
 * goes on. The wait is bounded, so a desk that never lets the other start can't hang the helper.
 */
final class Interleaving {
  private static final Duration PATIENCE = Duration.ofSeconds(1);

  private final List<BookLock> locks = new ArrayList<>();
  private final Set<Thread> started = ConcurrentHashMap.newKeySet();

  /** The lock for the book {@code name}. */
  ReentrantLock lockFor(String name) {
    var lock = new BookLock(name);
    locks.add(lock);
    return lock;
  }

  /** What {@code worker} holds and waits for: {@code w1 holds London, waits for NewYork}. */
  String whatHolds(Thread worker) {
    return worker.getName()
        + " holds "
        + names(lock -> lock.heldBy(worker))
        + ", waits for "
        + names(lock -> lock.hasQueuedThread(worker));
  }

  private String names(java.util.function.Predicate<BookLock> which) {
    var named = locks.stream().filter(which).map(lock -> lock.name);
    return named.collect(Collectors.joining(" and "));
  }

  /** Waits until another worker has taken a lock, or is waiting for one. */
  private void waitForTheOther() {
    long deadline = System.nanoTime() + PATIENCE.toNanos();
    while (started.size() < 2
        && locks.stream().noneMatch(ReentrantLock::hasQueuedThreads)
        && System.nanoTime() < deadline) {
      Thread.onSpinWait();
    }
  }

  /** A book's lock that pauses a worker after the first lock it takes. */
  private final class BookLock extends ReentrantLock {
    private static final long serialVersionUID = 1L;

    private final String name;

    BookLock(String name) {
      this.name = name;
    }

    boolean heldBy(Thread worker) {
      return worker.equals(getOwner());
    }

    @Override
    public void lock() {
      super.lock();
      if (started.add(Thread.currentThread())) {
        waitForTheOther();
      }
    }
  }
}
