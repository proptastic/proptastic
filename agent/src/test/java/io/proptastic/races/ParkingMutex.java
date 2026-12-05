package io.proptastic.races;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.LockSupport;

/**
 * 10. A first-in, first-out lock built on {@code LockSupport.park}, as its documentation writes
 * one: a thread waits its turn parked, and the one leaving unparks the next. With {@code
 * wakesFirst}, the one leaving unparks the next before it lets the lock go, so the next can wake,
 * find it still held, park again, and never be unparked: a lost wakeup.
 */
public final class ParkingMutex {
  private final AtomicBoolean locked = new AtomicBoolean();
  private final Queue<Thread> waiters = new ConcurrentLinkedQueue<>();
  private final boolean wakesFirst;
  private long count;

  /** A lock that lets go, then wakes the next, or, {@code wakesFirst}, the other way round. */
  public ParkingMutex(boolean wakesFirst) {
    this.wakesFirst = wakesFirst;
  }

  public void increment() {
    lock();
    try {
      count = count + 1;
    } finally {
      unlock();
    }
  }

  // a thread is itself, as the documentation's lock compares it
  @SuppressWarnings("ReferenceEquality")
  private void lock() {
    var current = Thread.currentThread();
    waiters.add(current);
    while (waiters.peek() != current || !locked.compareAndSet(false, true)) {
      LockSupport.park(this);
    }
    waiters.remove();
  }

  private void unlock() {
    if (wakesFirst) {
      LockSupport.unpark(waiters.peek());
      locked.set(false);
    } else {
      locked.set(false);
      LockSupport.unpark(waiters.peek());
    }
  }

  @Override
  public String toString() {
    return "count " + count;
  }
}
