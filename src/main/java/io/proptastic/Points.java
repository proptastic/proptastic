package io.proptastic;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.Lock;

/**
 * SPIKE, not for merging: what code instrumented by the spike's agent calls, so that proptastic
 * can switch threads at the code's own synchronisation, not only at its lock(…)s. Each method does
 * the plain thing off a schedule; on one, it's a point, and a lock or monitor another thread holds
 * makes this thread wait while another runs.
 */
public final class Points {
  private static final Map<Condition, Lock> CONDITIONS =
      Collections.synchronizedMap(new WeakHashMap<>());

  private Points() {}

  /** A point before {@code where}: a field read or write, a call to a concurrent class. */
  public static void point(String where) {
    var worker = Schedule.current();
    if (worker != null) {
      worker.point(where);
    }
  }

  /** Before {@code monitorenter} on {@code monitor}: waits while another thread holds it. */
  public static void monitorEnter(Object monitor) {
    var worker = Schedule.current();
    if (worker != null) {
      worker.acquire(monitor, worker.named(monitor, kind(monitor)), () -> {});
    }
  }

  /** Before {@code monitorexit} on {@code monitor}. */
  public static void monitorExit(Object monitor) {
    var worker = Schedule.current();
    if (worker != null) {
      worker.let(monitor, worker.named(monitor, kind(monitor)), () -> {});
    }
  }

  /** In place of {@code lock.lock()}. */
  public static void lock(Lock lock) {
    var worker = Schedule.current();
    if (worker == null) {
      lock.lock();
    } else {
      worker.acquire(lock, worker.named(lock, kind(lock)), lock::lock);
    }
  }

  /** In place of {@code lock.lockInterruptibly()}. */
  public static void lockInterruptibly(Lock lock) throws InterruptedException {
    if (Schedule.current() == null) {
      lock.lockInterruptibly();
    } else {
      lock(lock);
    }
  }

  /** In place of {@code lock.tryLock()}: free now, or not. */
  public static boolean tryLock(Lock lock) {
    var worker = Schedule.current();
    if (worker == null) {
      return lock.tryLock();
    }
    worker.point("tries " + worker.named(lock, kind(lock)));
    return lock.tryLock();
  }

  /** In place of {@code lock.tryLock(time, unit)}: on a schedule, no time passes. */
  public static boolean tryLock(Lock lock, long time, TimeUnit unit) throws InterruptedException {
    return Schedule.current() == null ? lock.tryLock(time, unit) : tryLock(lock);
  }

  /** In place of {@code lock.unlock()}. */
  public static void unlock(Lock lock) {
    var worker = Schedule.current();
    if (worker == null) {
      lock.unlock();
    } else {
      worker.let(lock, worker.named(lock, kind(lock)), lock::unlock);
    }
  }

  /** In place of {@code lock.newCondition()}: remembers whose condition it is. */
  public static Condition newCondition(Lock lock) {
    var condition = lock.newCondition();
    CONDITIONS.put(condition, lock);
    return condition;
  }

  /** In place of {@code condition.await()}. */
  // the caller's own loop around await() handles spurious wakeups, as it must off a schedule
  @SuppressWarnings("WaitNotInLoop")
  public static void await(Condition condition) throws InterruptedException {
    var worker = Schedule.current();
    var lock = CONDITIONS.get(condition);
    if (worker == null || lock == null) {
      condition.await();
      return;
    }
    worker.await(
        condition,
        lock,
        worker.named(lock, kind(lock)),
        held -> repeat(held, lock::unlock),
        held -> repeat(held, lock::lock));
  }

  /** In place of {@code condition.awaitUninterruptibly()}. */
  public static void awaitUninterruptibly(Condition condition) {
    try {
      await(condition);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  /** In place of {@code condition.signal()}. */
  public static void signal(Condition condition) {
    var worker = Schedule.current();
    if (worker == null || !CONDITIONS.containsKey(condition)) {
      condition.signal();
    } else {
      worker.signal(condition, false);
    }
  }

  /** In place of {@code condition.signalAll()}. */
  public static void signalAll(Condition condition) {
    var worker = Schedule.current();
    if (worker == null || !CONDITIONS.containsKey(condition)) {
      condition.signalAll();
    } else {
      worker.signal(condition, true);
    }
  }

  private static void repeat(int times, Runnable action) {
    for (int i = 0; i < times; i++) {
      action.run();
    }
  }

  private static String kind(Object held) {
    if (held instanceof ScheduledLock scheduled) {
      return scheduled.shown();
    }
    var type = held instanceof Class<?> named ? named : held.getClass();
    return (held instanceof Lock ? "" : "monitor of ") + type.getSimpleName();
  }
}
