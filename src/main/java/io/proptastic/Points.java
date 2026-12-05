package io.proptastic;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.DelayQueue;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.LockSupport;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.concurrent.locks.StampedLock;
import java.util.function.LongSupplier;
import org.jspecify.annotations.Nullable;

/**
 * What code rewritten by proptastic's agent calls, so that {@code .threads(n)} can switch threads
 * at the code's own synchronisation and shared fields, not only at its steps and {@code lock(…)}s
 * (decision 65). Each method does the plain thing off a schedule; on one, it's a point where
 * another thread may run, and a lock or monitor another thread holds makes this thread wait while
 * another runs. What blocks but has a call that only tries, a blocking queue's {@code put} and
 * {@code take}, a {@code StampedLock}, a lock held through another of its views, is tried, and
 * tried again each time another thread has moved; a park waits for its unpark. This is the one
 * interface between the scheduler and any rewriter: a rewriter for another JDK calls the same
 * methods.
 */
@Internal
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
    } else if (lock instanceof ScheduledLock) {
      worker.acquire(lock, worker.named(lock, kind(lock)), lock::lock);
    } else if (shared(lock)) {
      var shown = worker.named(lock, kind(lock));
      worker.point("takes " + shown);
      worker.until(shown, false, lock::tryLock);
    } else {
      worker.acquireTrying(lock, worker.named(lock, kind(lock)), lock::tryLock);
    }
  }

  /**
   * Whether {@code lock} is a read lock, which threads hold at once: tried until it's free of a
   * writer, and never held by one thread alone.
   */
  private static boolean shared(Lock lock) {
    return lock instanceof ReentrantReadWriteLock.ReadLock
        || lock.getClass().getName().equals("java.util.concurrent.locks.StampedLock$ReadLockView");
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
    var shown = worker.named(lock, kind(lock));
    if (lock instanceof ScheduledLock || shared(lock)) {
      worker.point("tries " + shown);
      return lock.tryLock();
    }
    return worker.tryAcquire(lock, shown, lock::tryLock);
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

  /** In place of {@code LockSupport.park()}: on a schedule, waits for an unpark. */
  public static void park() {
    park(false, LockSupport::park);
  }

  /** In place of {@code LockSupport.park(blocker)}. */
  public static void park(Object blocker) {
    park(false, () -> LockSupport.park(blocker));
  }

  /**
   * In place of {@code LockSupport.parkNanos(nanos)}: on a schedule, no time passes, so it waits
   * for an unpark, or until no other thread could run, as its time would run out.
   */
  public static void parkNanos(long nanos) {
    park(true, () -> LockSupport.parkNanos(nanos));
  }

  /** In place of {@code LockSupport.parkNanos(blocker, nanos)}. */
  public static void parkNanos(Object blocker, long nanos) {
    park(true, () -> LockSupport.parkNanos(blocker, nanos));
  }

  /** In place of {@code LockSupport.parkUntil(deadline)}: as {@link #parkNanos(long)}. */
  public static void parkUntil(long deadline) {
    park(true, () -> LockSupport.parkUntil(deadline));
  }

  /** In place of {@code LockSupport.parkUntil(blocker, deadline)}. */
  public static void parkUntil(Object blocker, long deadline) {
    park(true, () -> LockSupport.parkUntil(blocker, deadline));
  }

  private static void park(boolean timed, Runnable plain) {
    var worker = Schedule.current();
    if (worker == null) {
      plain.run();
    } else {
      worker.codePoint("calls LockSupport.park");
      worker.park(timed);
    }
  }

  /** In place of {@code LockSupport.unpark(thread)}: a thread of the schedule's, or a real one. */
  public static void unpark(@Nullable Thread thread) {
    var worker = Schedule.current();
    if (worker != null) {
      worker.codePoint("calls LockSupport.unpark");
    }
    if (thread != null && (worker == null || !worker.unpark(thread))) {
      LockSupport.unpark(thread);
    }
  }

  /** In place of {@code queue.put(element)}: on a schedule, offered until there's room. */
  public static <E> void put(BlockingQueue<E> queue, E element) throws InterruptedException {
    var worker = Schedule.current();
    if (worker == null || unscheduled(queue)) {
      queue.put(element);
      return;
    }
    worker.codePoint("calls " + named(queue) + ".put");
    worker.until("room in " + worker.named(queue, named(queue)), false, () -> queue.offer(element));
  }

  /** In place of {@code queue.take()}: on a schedule, polled until there's an element. */
  public static <E> E take(BlockingQueue<E> queue) throws InterruptedException {
    var worker = Schedule.current();
    if (worker == null || unscheduled(queue)) {
      return queue.take();
    }
    worker.codePoint("calls " + named(queue) + ".take");
    var taken = new ArrayList<E>(1);
    worker.until(
        "an element of " + worker.named(queue, named(queue)), false, () -> polled(queue, taken));
    return taken.get(0);
  }

  /**
   * In place of {@code queue.offer(element, timeout, unit)}: on a schedule, no time passes, so it's
   * offered until there's room, or no other thread could run, as its time would run out.
   */
  public static <E> boolean offer(BlockingQueue<E> queue, E element, long timeout, TimeUnit unit)
      throws InterruptedException {
    var worker = Schedule.current();
    if (worker == null || unscheduled(queue)) {
      return queue.offer(element, timeout, unit);
    }
    worker.codePoint("calls " + named(queue) + ".offer");
    return worker.until(
        "room in " + worker.named(queue, named(queue)), true, () -> queue.offer(element));
  }

  /**
   * In place of {@code queue.poll(timeout, unit)}: as {@link #offer(BlockingQueue, Object, long,
   * TimeUnit)}.
   */
  public static <E> @Nullable E poll(BlockingQueue<E> queue, long timeout, TimeUnit unit)
      throws InterruptedException {
    var worker = Schedule.current();
    if (worker == null || unscheduled(queue)) {
      return queue.poll(timeout, unit);
    }
    worker.codePoint("calls " + named(queue) + ".poll");
    var taken = new ArrayList<E>(1);
    boolean polled =
        worker.until(
            "an element of " + worker.named(queue, named(queue)), true, () -> polled(queue, taken));
    return polled ? taken.get(0) : null;
  }

  private static <E> boolean polled(BlockingQueue<E> queue, List<E> taken) {
    var element = queue.poll();
    if (element == null) {
      return false;
    }
    taken.add(element);
    return true;
  }

  /**
   * Whether {@code queue} hands over in a way no try can stand in for: a {@code SynchronousQueue}'s
   * put waits for a take, and a {@code DelayQueue}'s elements wait for real time. Its calls block
   * for real, and a thread blocked in one is said to be.
   */
  private static boolean unscheduled(BlockingQueue<?> queue) {
    return queue instanceof SynchronousQueue || queue instanceof DelayQueue;
  }

  /** In place of {@code lock.writeLock()}: on a schedule, tried until it's free. */
  public static long writeLock(StampedLock lock) {
    return Schedule.current() == null
        ? lock.writeLock()
        : stamped(lock, true, false, lock::tryWriteLock);
  }

  /** In place of {@code lock.writeLockInterruptibly()}. */
  public static long writeLockInterruptibly(StampedLock lock) throws InterruptedException {
    return Schedule.current() == null ? lock.writeLockInterruptibly() : writeLock(lock);
  }

  /** In place of {@code lock.readLock()}: on a schedule, tried until no thread writes. */
  public static long readLock(StampedLock lock) {
    return Schedule.current() == null
        ? lock.readLock()
        : stamped(lock, false, false, lock::tryReadLock);
  }

  /** In place of {@code lock.readLockInterruptibly()}. */
  public static long readLockInterruptibly(StampedLock lock) throws InterruptedException {
    return Schedule.current() == null ? lock.readLockInterruptibly() : readLock(lock);
  }

  /**
   * In place of {@code lock.tryWriteLock(time, unit)}: on a schedule, no time passes, so it's tried
   * until it's free, or no other thread could run, as its time would run out.
   */
  public static long tryWriteLock(StampedLock lock, long time, TimeUnit unit)
      throws InterruptedException {
    return Schedule.current() == null
        ? lock.tryWriteLock(time, unit)
        : stamped(lock, true, true, lock::tryWriteLock);
  }

  /** In place of {@code lock.tryReadLock(time, unit)}: as {@link #tryWriteLock}. */
  public static long tryReadLock(StampedLock lock, long time, TimeUnit unit)
      throws InterruptedException {
    return Schedule.current() == null
        ? lock.tryReadLock(time, unit)
        : stamped(lock, false, true, lock::tryReadLock);
  }

  /**
   * On a schedule, a stamp from {@code attempt}, which {@code writes} or reads: tried until it's
   * not 0, or, {@code timed}, 0 once no other thread could run.
   */
  private static long stamped(
      StampedLock lock, boolean writes, boolean timed, LongSupplier attempt) {
    var worker = Objects.requireNonNull(Schedule.current());
    var call = writes ? "writeLock" : "readLock";
    worker.codePoint("calls StampedLock." + (timed ? "try" + capitalized(call) : call));
    var shown =
        (writes ? "the write lock of " : "a read lock of ") + worker.named(lock, "StampedLock");
    long[] stamp = new long[1];
    worker.until(
        shown,
        timed,
        () -> {
          stamp[0] = attempt.getAsLong();
          return stamp[0] != 0;
        });
    return stamp[0];
  }

  private static String capitalized(String word) {
    return Character.toUpperCase(word.charAt(0)) + word.substring(1);
  }

  /** {@code LinkedBlockingQueue}: a queue's class, as its calls are named. */
  private static String named(Object held) {
    var simple = held.getClass().getSimpleName();
    return simple.isEmpty() ? held.getClass().getName() : simple;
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
