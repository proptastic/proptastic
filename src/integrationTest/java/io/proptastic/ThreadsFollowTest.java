package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/** Steps on threads checked against a model as well as against themselves (decision 209). */
class ThreadsFollowTest {
  interface Till {
    boolean pay(long amount);
  }

  /** The model: what a till with 100 in it should do. */
  static class Plain implements Till {
    long left = 100;

    @Override
    public boolean pay(long amount) {
      if (left < amount) {
        return false;
      }
      left -= amount;
      return true;
    }
  }

  /** A till that's right, its check and its payment under one lock. */
  static final class Held extends Plain {
    private final ReentrantLock lock = lock("till");

    @Override
    public boolean pay(long amount) {
      lock.lock();
      try {
        return super.pay(amount);
      } finally {
        lock.unlock();
      }
    }
  }

  /** A till that pays more than it has, on any number of threads. */
  static final class Generous implements Till {
    @Override
    public boolean pay(long amount) {
      return true;
    }
  }

  /** A till that checks under the lock, then pays under it again: a race. */
  static final class Torn implements Till {
    private final ReentrantLock lock = lock("till");
    private long left = 100;

    @Override
    public boolean pay(long amount) {
      if (!covers(amount)) {
        return false;
      }
      take(amount);
      return true;
    }

    private boolean covers(long amount) {
      lock.lock();
      try {
        return left >= amount;
      } finally {
        lock.unlock();
      }
    }

    private void take(long amount) {
      lock.lock();
      try {
        left -= amount;
      } finally {
        lock.unlock();
      }
    }
  }

  private static ThreadedProperty<Till> paying(Supplier<Till> till) {
    return forAll(
            steps(till)
                .step(
                    "pay", longs().atLeast(1).atMost(200), (to, amount) -> record(to.pay(amount))))
        .threads(2)
        .seed(0x5eed);
  }

  private static String failure(ThreadedProperty<Till> property) {
    return assertThrows(AssertionError.class, () -> property.follows(Plain::new)).getMessage();
  }

  @Test
  void aTillThatKeepsTheBooksFollowsTheModel() {
    paying(Held::new).follows(Plain::new);
  }

  /** The threads alone can't tell: one at a time, it pays too. */
  @Test
  void aStepWrongOnOneThreadPassesAloneAndFailsOnTheModel() {
    paying(Generous::new).check();
    var said = failure(paying(Generous::new));
    assertTrue(
        said.contains("no order of the steps, one at a time on the model, gives what they saw"),
        said);
    assertTrue(said.contains("first: pay(101) → true"), said);
    assertTrue(said.contains("on the model:   pay(101) → false"), said);
    assertTrue(
        said.contains(
            "not a race: one at a time, the code gives these answers too, and the model doesn't"),
        said);
  }

  @Test
  void aRaceIsStillSaidAsARace() {
    var said = failure(paying(Torn::new));
    assertTrue(
        said.contains("no order of the threads' steps, one at a time, gives what they saw"), said);
  }

  @Test
  void theModelIsTakenThroughTheFirstStepsToo() {
    var pinned =
        paying(Generous::new)
            .example(first(step("pay", 60L)), thread(step("pay", 60L)), thread())
            .tries(0);
    var said = failure(pinned);
    assertTrue(said.contains("first: pay(60) → true"), said);
    assertTrue(said.contains("thread 1: pay(60) → true"), said);
    assertTrue(said.contains("on the model:   pay(60) → true, then pay(60) → false"), said);
  }

  @Test
  void aPassSaysItFitsTheModelToo() {
    var steps = steps(Plain::new).step("pay", longs(), Plain::pay).script();
    var alone = new Threads<>(steps, 2);
    var fits = "each fits an order of its steps, one at a time";
    assertEquals(List.of(true, false), said(alone, fits));
    assertEquals(List.of(true, true), said(alone.following(Plain::new), fits));
  }

  /** Whether the claim says {@code fits}, and that it did on the model. */
  private static List<Boolean> said(Threads<Plain> threads, String fits) {
    var searched = new Searched();
    searched.add(new Searched.Run(2, 3));
    var claim = threads.claim(searched, 1);
    return List.of(claim.contains(fits), claim.contains(fits + ", on the code and on the model"));
  }
}
