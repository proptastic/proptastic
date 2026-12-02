package io.proptastic;

import io.proptastic.core.Show;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import org.jspecify.annotations.Nullable;

/**
 * A lock proptastic schedules, from {@link Proptastic#lock(String)}. On a thread proptastic runs
 * steps on, taking it is a point where another thread may run, and a thread that asks for it while
 * another holds it waits, so the schedule says who gets it. Anywhere else it's a plain {@link
 * java.util.concurrent.locks.ReentrantLock}.
 */
final class ScheduledLock extends java.util.concurrent.locks.ReentrantLock {
  private static final long serialVersionUID = 1L;

  private final String name;

  ScheduledLock(String name) {
    this.name = name;
  }

  /** {@code "account"}: its name as a failure shows it. */
  String shown() {
    return Show.quoted(name);
  }

  /** The thread that holds it, if any. */
  @Nullable Thread owner() {
    return getOwner();
  }

  @Override
  public void lock() {
    var worker = Schedule.current();
    if (worker == null) {
      super.lock();
    } else {
      worker.take(this);
    }
  }

  @Override
  public void lockInterruptibly() throws InterruptedException {
    if (Schedule.current() == null) {
      super.lockInterruptibly();
    } else {
      lock();
    }
  }

  @Override
  public boolean tryLock() {
    var worker = Schedule.current();
    if (worker == null) {
      return super.tryLock();
    }
    worker.point();
    return super.tryLock();
  }

  @Override
  public boolean tryLock(long timeout, TimeUnit unit) throws InterruptedException {
    // on a schedule, no time passes: it's free now, or it isn't
    return Schedule.current() == null ? super.tryLock(timeout, unit) : tryLock();
  }

  @Override
  public void unlock() {
    var worker = Schedule.current();
    if (worker == null) {
      super.unlock();
    } else {
      worker.release(this);
    }
  }

  /**
   * Refused: waiting on a condition isn't a point proptastic schedules yet, so a thread waiting on
   * one would hang the schedule.
   */
  @Override
  public Condition newCondition() {
    throw new UnsupportedOperationException(
        "a lock(…) has no conditions yet: proptastic can't schedule a thread waiting on one");
  }

  /** Takes it now, the schedule having said this thread may. */
  void takeNow() {
    super.lock();
  }

  /** Lets it go now. */
  void releaseNow() {
    super.unlock();
  }
}
