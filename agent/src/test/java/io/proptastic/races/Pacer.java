package io.proptastic.races;

/** Waits a moment for work, then goes on without it: a timed wait nothing may end but its time. */
public final class Pacer {
  private int beats;

  // a pause, not a wait for a condition: the race kit's timed wait, on purpose
  @SuppressWarnings("WaitNotInLoop")
  public synchronized void beat() throws InterruptedException {
    wait(5);
    beats++;
  }

  @Override
  public synchronized String toString() {
    return "beats " + beats;
  }
}
