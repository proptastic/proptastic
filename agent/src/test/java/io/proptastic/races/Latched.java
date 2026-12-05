package io.proptastic.races;

import java.util.concurrent.CountDownLatch;

/**
 * 12. A gate on a {@code CountDownLatch}, which proptastic doesn't schedule: {@code pass} waits for
 * {@code open}, and blocks for real.
 */
public final class Latched {
  private final CountDownLatch gate = new CountDownLatch(1);

  public void open() {
    gate.countDown();
  }

  public void pass() throws InterruptedException {
    gate.await();
  }

  @Override
  public String toString() {
    return "gate " + (gate.getCount() == 0 ? "open" : "shut");
  }
}
