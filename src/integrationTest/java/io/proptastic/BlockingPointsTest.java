package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.Settings;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Queue;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.concurrent.locks.StampedLock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * What blocks but can be tried, written out as the agent rewrites it (decision 65): a blocking
 * queue's put and take, a park and its unpark, a {@code StampedLock}, a read lock held by many, and
 * a lock taken by {@code tryLock}. Each is scheduled, so correct code passes and a thread waiting
 * for what no thread will give is a deadlock, never a thread stuck for real.
 */
class BlockingPointsTest {
  @TempDir Path dir;

  @BeforeEach
  void quietly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.DIR, dir.toString());
  }

  @AfterEach
  void asBefore() {
    System.clearProperty(Settings.REPLAY);
    System.clearProperty(Settings.DIR);
    System.clearProperty(Settings.SHRINK);
    Schedule.stuckAfter = Schedule.STUCK;
  }

  private static String failureOf(ThreadedProperty<?> property) {
    return assertThrows(AssertionError.class, property::check).getMessage();
  }

  /** A belt with room for one, as rewritten. */
  static final class Belt {
    private final BlockingQueue<String> parcels = new ArrayBlockingQueue<>(1);

    String relay(String parcel) throws InterruptedException {
      Points.put(parcels, parcel);
      return Points.take(parcels);
    }

    void placeIfEmpty(String parcel) throws InterruptedException {
      Points.point("calls ArrayBlockingQueue.isEmpty");
      if (parcels.isEmpty()) {
        Points.put(parcels, parcel);
      }
    }

    @Override
    public String toString() {
      return "parcels " + parcels;
    }
  }

  @Test
  void aRelayThroughABlockingQueuePasses() {
    forAll(
            steps(Belt::new)
                .step("relay", elements("a", "b"), (belt, parcel) -> record(belt.relay(parcel))))
        .threads(2)
        .seed(1)
        .check();
  }

  @Test
  void aPutNoThreadWillMakeRoomForIsADeadlock() {
    var said =
        failureOf(
            forAll(steps(Belt::new).step("placeIfEmpty", elements("a", "b"), Belt::placeIfEmpty))
                .threads(2)
                .seed(1));
    assertThat(said)
        .startsWith("deadlock: thread ")
        .contains("waits for room in ArrayBlockingQueue");
  }

  @Test
  void aTimedOfferAndPollRunOutWhenNoThreadCouldRun() {
    forAll(
            steps(Belt::new)
                .step(
                    "fillThenEmpty",
                    belt -> {
                      assertTrue(Points.offer(belt.parcels, "a", 1, TimeUnit.MILLISECONDS));
                      assertFalse(Points.offer(belt.parcels, "b", 1, TimeUnit.MILLISECONDS));
                      assertEquals("a", Points.poll(belt.parcels, 1, TimeUnit.MILLISECONDS));
                      assertNull(Points.poll(belt.parcels, 1, TimeUnit.MILLISECONDS));
                    }))
        .threads(2)
        .example(thread(step("fillThenEmpty")), thread())
        .tries(0)
        .check();
  }

  @Test
  void aSynchronousQueueBlocksForRealAndIsSaidToBe() {
    Schedule.stuckAfter = Duration.ofMillis(300);
    // each stuck run leaves its thread waiting for ever: one is enough
    System.setProperty(Settings.SHRINK, "false");
    var said =
        failureOf(
            forAll(
                    steps(() -> new SynchronousQueue<String>())
                        .step("put", queue -> Points.put(queue, "a")))
                .threads(2)
                .example(thread(step("put")), thread())
                .tries(0));
    assertThat(said)
        .startsWith(
            "thread 1 is blocked in SynchronousQueue.put, which proptastic doesn't schedule");
  }

  /** {@code LockSupport}'s first-in, first-out lock, as rewritten; or waking the next too soon. */
  static final class ParkingMutex {
    private final AtomicBoolean locked = new AtomicBoolean();
    private final Queue<Thread> waiters = new ConcurrentLinkedQueue<>();
    private final boolean wakesFirst;
    private int count;

    ParkingMutex(boolean wakesFirst) {
      this.wakesFirst = wakesFirst;
    }

    // a thread is itself, as the documentation's lock compares it
    @SuppressWarnings("ReferenceEquality")
    void increment() {
      var current = Thread.currentThread();
      waiters.add(current);
      while (waiters.peek() != current || !locked.compareAndSet(false, true)) {
        Points.park(this);
      }
      waiters.remove();
      Points.point("reads ParkingMutex.count");
      count = count + 1;
      if (wakesFirst) {
        Points.unpark(waiters.peek());
        Points.point("calls AtomicBoolean.set");
        locked.set(false);
      } else {
        locked.set(false);
        Points.unpark(waiters.peek());
      }
    }

    @Override
    public String toString() {
      return "count " + count;
    }
  }

  @Test
  void aLockBuiltOnParkPassesAndAWakeupLostIsADeadlock() {
    forAll(steps(() -> new ParkingMutex(false)).step("increment", ParkingMutex::increment))
        .threads(2)
        .seed(1)
        .check();
    var said =
        failureOf(
            forAll(steps(() -> new ParkingMutex(true)).step("increment", ParkingMutex::increment))
                .threads(2)
                .seed(1));
    assertThat(said)
        .startsWith("deadlock: thread ")
        .contains("parks, and no thread will unpark it");
  }

  @Test
  void aTimedParkWakesWhenNoThreadCouldRun() {
    forAll(
            steps(Object::new)
                .step("parkNanos", state -> Points.parkNanos(1_000))
                .step("parkNanosFor", state -> Points.parkNanos(state, 1_000))
                .step("parkUntil", state -> Points.parkUntil(System.currentTimeMillis()))
                .step("parkUntilFor", state -> Points.parkUntil(state, 0)))
        .threads(2)
        .tries(20)
        .seed(1)
        .check();
  }

  @Test
  void anUnparkGivenFirstLetsTheNextParkGoOn() {
    forAll(
            steps(Object::new)
                .step(
                    "unparkThenPark",
                    state -> {
                      Points.unpark(Thread.currentThread());
                      Points.park();
                    }))
        .threads(2)
        .seed(1)
        .check();
  }

  /** Two books under {@code StampedLock}s, as rewritten. */
  static final class StampedBooks {
    private final StampedLock londonLock = new StampedLock();
    private final StampedLock newYorkLock = new StampedLock();
    private long london;

    void add(long amount) {
      long stamp = Points.writeLock(londonLock);
      Points.point("reads StampedBooks.london");
      london += amount;
      londonLock.unlockWrite(stamp);
    }

    long total() throws InterruptedException {
      long stamp = Points.readLockInterruptibly(londonLock);
      Points.point("reads StampedBooks.london");
      long total = london;
      londonLock.unlockRead(stamp);
      return total;
    }

    void move(boolean fromLondon) throws InterruptedException {
      var first = fromLondon ? londonLock : newYorkLock;
      var second = fromLondon ? newYorkLock : londonLock;
      long firstStamp = Points.writeLockInterruptibly(first);
      long secondStamp = Points.writeLock(second);
      second.unlockWrite(secondStamp);
      first.unlockWrite(firstStamp);
    }

    @Override
    public String toString() {
      return "london " + london;
    }
  }

  @Test
  void stampedReadsAndWritesPassAndTwoTakenEitherWayRoundDeadlock() {
    forAll(
            steps(StampedBooks::new)
                .step("add", longs().atLeast(1).atMost(9), StampedBooks::add)
                .step("total", books -> record(books.total())))
        .threads(2)
        .seed(1)
        .check();
    var said =
        failureOf(
            forAll(steps(StampedBooks::new).step("move", booleans(), StampedBooks::move))
                .threads(2)
                .seed(1));
    assertThat(said)
        .startsWith("deadlock: thread ")
        .contains("waits for the write lock of StampedLock #")
        .doesNotContain("holds nothing");
  }

  /** A {@code StampedLock}, shown the same in every run. */
  static final class Stamped {
    final StampedLock lock = new StampedLock();

    @Override
    public String toString() {
      return "a stamped lock";
    }
  }

  @Test
  void aTimedStampTriedWhileAnotherHoldsItRunsOut() {
    forAll(
            steps(Stamped::new)
                .step(
                    "holdAndTry",
                    stamped -> {
                      var lock = stamped.lock;
                      long stamp = Points.writeLock(lock);
                      // No time passes on a schedule, but checking that the threads' steps fit
                      // an order replays them off it, where the lock waits for real: 1 ms took
                      // 96 s over the replays, so the time is 0. It's still the timed call.
                      assertEquals(0, Points.tryWriteLock(lock, 0, TimeUnit.MILLISECONDS));
                      assertEquals(0, Points.tryReadLock(lock, 0, TimeUnit.MILLISECONDS));
                      lock.unlockWrite(stamp);
                      lock.unlockRead(Points.readLock(lock));
                    }))
        .threads(2)
        .tries(20)
        .seed(1)
        .check();
  }

  /** A total under a read-write lock, as rewritten: reads held by many, a write by one. */
  static final class Shared {
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private long total;

    void add(long amount) {
      Points.lock(lock.writeLock());
      Points.point("reads Shared.total");
      total += amount;
      Points.unlock(lock.writeLock());
    }

    long read() {
      Points.lock(lock.readLock());
      Points.point("reads Shared.total");
      long read = total;
      if (Points.tryLock(lock.readLock())) {
        Points.unlock(lock.readLock());
      }
      Points.unlock(lock.readLock());
      return read;
    }

    @Override
    public String toString() {
      return "total " + total;
    }
  }

  @Test
  void aReadWriteLocksViewsAreScheduledTogether() {
    forAll(
            steps(Shared::new)
                .step("add", longs().atLeast(1).atMost(9), Shared::add)
                .step("read", shared -> record(shared.read())))
        .threads(2)
        .seed(1)
        .check();
  }

  /** A count under a lock some take by trying it, as rewritten. */
  static final class Tried {
    private final ReentrantLock lock = new ReentrantLock();
    private int count;

    void increment() {
      if (!Points.tryLock(lock)) {
        Points.lock(lock);
      }
      Points.point("reads Tried.count");
      count = count + 1;
      Points.unlock(lock);
    }

    @Override
    public String toString() {
      return "count " + count;
    }
  }

  @Test
  void aLockTakenByTryingItMakesAnotherWaitForIt() {
    forAll(steps(Tried::new).step("increment", Tried::increment)).threads(2).seed(1).check();
  }

  @Test
  void offAScheduleEachDoesThePlainThing() throws InterruptedException {
    var queue = new ArrayBlockingQueue<String>(1);
    Points.put(queue, "a");
    assertEquals("a", Points.take(queue));
    assertTrue(Points.offer(queue, "b", 1, TimeUnit.MILLISECONDS));
    assertEquals("b", Points.poll(queue, 1, TimeUnit.MILLISECONDS));
    assertNull(Points.poll(queue, 1, TimeUnit.MILLISECONDS));
    var lock = new StampedLock();
    lock.unlockWrite(Points.writeLock(lock));
    lock.unlockWrite(Points.writeLockInterruptibly(lock));
    lock.unlockWrite(Points.tryWriteLock(lock, 1, TimeUnit.MILLISECONDS));
    lock.unlockRead(Points.readLock(lock));
    lock.unlockRead(Points.readLockInterruptibly(lock));
    lock.unlockRead(Points.tryReadLock(lock, 1, TimeUnit.MILLISECONDS));
    Points.unpark(Thread.currentThread());
    Points.park();
    Points.unpark(Thread.currentThread());
    Points.park(this);
    Points.parkNanos(1);
    Points.parkNanos(this, 1);
    Points.parkUntil(0);
    Points.parkUntil(this, 0);
    Points.unpark(null);
    var readWrite = new ReentrantReadWriteLock();
    Points.lock(readWrite.readLock());
    Points.unlock(readWrite.readLock());
  }

  @Test
  void aThreadNotBlockedInAConcurrentCallIsNotSaidToBe() {
    var trace = Thread.currentThread().getStackTrace();
    assertThat(Blocked.in(Thread.State.RUNNABLE, trace)).isEmpty();
    assertThat(Blocked.in(Thread.State.WAITING, trace)).isEmpty();
    assertThat(Blocked.in(Thread.State.WAITING, new StackTraceElement[0])).isEmpty();
  }
}
