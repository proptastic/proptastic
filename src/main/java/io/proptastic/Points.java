package io.proptastic;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.Lock;

/**
 * What code rewritten by proptastic's agent calls, so that {@code .threads(n)} can switch threads
 * at the code's own synchronisation and shared fields, not only at its steps and {@code lock(…)}s
 * (decision 65). Each method does the plain thing off a schedule; on one, it's a point where
 * another thread may run, and a lock or monitor another thread holds makes this thread wait while
 * another runs. This is the one interface between the scheduler and any rewriter: a rewriter for
 * another JDK calls the same methods.
 */
public final class Points {
  private static final Map<Condition, Lock> CONDITIONS =
      Collections.synchronizedMap(new WeakHashMap<>());

  /** Each call no point can be put inside that rewritten code has made, as it was first noted. */
  private static final Set<String> NOTED = ConcurrentHashMap.newKeySet();

  /** Those not yet said by a pass. */
  private static final Queue<String> UNSAID = new ConcurrentLinkedQueue<>();

  private Points() {}

  /**
   * Before a call that does what no point can be put inside, {@code where}: {@code Minted.mint
   * defines a hidden class, which the agent can't rewrite}. The next pass of steps on threads says
   * it, once, as a race there can be missed.
   */
  public static void unswitched(String where) {
    if (NOTED.add(where)) {
      UNSAID.add(where);
    }
  }

  /** The calls noted since a pass last said them, in order, each said once. */
  static List<String> unsaid() {
    var said = new ArrayList<String>();
    for (var where = UNSAID.poll(); where != null; where = UNSAID.poll()) {
      said.add(where);
    }
    Collections.sort(said);
    return said;
  }

  /** A point before {@code where}: a field read or write, a call to a concurrent class. */
  public static void point(String where) {
    var worker = Schedule.current();
    if (worker != null) {
      worker.codePoint(where);
    }
  }

  /** Before {@code monitorenter} on {@code monitor}: waits while another thread holds it. */
  public static void monitorEnter(Object monitor) {
    var worker = Schedule.current();
    if (worker != null) {
      worker.acquire(monitor, worker.named(monitor, kind(monitor)), () -> {});
    }
  }

  /**
   * Before {@code monitorenter} on {@code monitor}, in code of {@code owner}'s, the object or the
   * class whose method it is: named by the field of {@code owner}'s that holds it, {@code monitor
   * of Transfers.london}, else by its class.
   */
  public static void monitorEnter(Object monitor, Object owner) {
    var worker = Schedule.current();
    if (worker != null) {
      worker.acquire(monitor, worker.named(monitor, Monitors.kind(monitor, owner)), () -> {});
    }
  }

  /** In place of {@code monitor.wait()}: on a schedule, lets it go until a notify. */
  public static void waitOn(Object monitor) throws InterruptedException {
    waitOn(monitor, false);
  }

  /**
   * In place of {@code monitor.wait(millis)}: on a schedule, no time passes, so it wakes on a
   * notify, or when no other thread could run, as its time would run out.
   */
  // stands in for the caller's own wait, inside the caller's own loop
  @SuppressWarnings("WaitNotInLoop")
  public static void waitOn(Object monitor, long millis) throws InterruptedException {
    if (Schedule.current() == null) {
      monitor.wait(millis);
    } else {
      waitOn(monitor, true);
    }
  }

  /** In place of {@code monitor.wait(millis, nanos)}: as {@link #waitOn(Object, long)}. */
  // stands in for the caller's own wait, inside the caller's own loop
  @SuppressWarnings("WaitNotInLoop")
  public static void waitOn(Object monitor, long millis, int nanos) throws InterruptedException {
    if (Schedule.current() == null) {
      monitor.wait(millis, nanos);
    } else {
      waitOn(monitor, true);
    }
  }

  // the caller's own loop around wait() handles spurious wakeups, as it must off a schedule
  @SuppressWarnings("WaitNotInLoop")
  private static void waitOn(Object monitor, boolean timed) throws InterruptedException {
    var worker = Schedule.current();
    if (worker == null) {
      monitor.wait();
      return;
    }
    var shown = worker.named(monitor, kind(monitor));
    int held = worker.letForWait(monitor, shown, timed);
    // a real wait lets the monitor go for real, so the thread the schedule picked can take it
    while (!worker.waited()) {
      monitor.wait(1);
    }
    worker.retake(monitor, shown, held);
  }

  /** In place of {@code monitor.notify()}. */
  public static void notifyOn(Object monitor) {
    var worker = Schedule.current();
    if (worker != null) {
      worker.signal(monitor, false);
    }
    monitor.notifyAll();
  }

  /** In place of {@code monitor.notifyAll()}. */
  public static void notifyAllOn(Object monitor) {
    var worker = Schedule.current();
    if (worker != null) {
      worker.signal(monitor, true);
    }
    monitor.notifyAll();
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
        new Schedule.Reentry(held -> repeat(held, lock::unlock), held -> repeat(held, lock::lock)));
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
    return Monitors.byClass(held);
  }
}
