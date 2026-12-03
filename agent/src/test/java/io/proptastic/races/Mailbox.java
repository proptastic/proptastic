package io.proptastic.races;

/** One letter at a time: {@code put} waits while it's full, {@code take} while it's empty. */
public final class Mailbox {
  private String letter;
  private final boolean checksOnce;

  /**
   * A mailbox that waits as it should, or, {@code checksOnce}, with {@code if} for {@code while}.
   */
  public Mailbox(boolean checksOnce) {
    this.checksOnce = checksOnce;
  }

  // checksOnce is the race the kit finds: a wait with no loop around it, on purpose
  @SuppressWarnings("WaitNotInLoop")
  public synchronized void put(String sent) throws InterruptedException {
    if (checksOnce) {
      if (letter != null) {
        wait();
      }
    } else {
      while (letter != null) {
        wait();
      }
    }
    letter = sent;
    notifyAll();
  }

  public synchronized String take() throws InterruptedException {
    while (letter == null) {
      wait();
    }
    var taken = letter;
    letter = null;
    notifyAll();
    return taken;
  }

  /** A letter in and the next one out, as a relay passes a baton. */
  public String relay(String sent) throws InterruptedException {
    put(sent);
    return take();
  }

  @Override
  public synchronized String toString() {
    return letter == null ? "empty" : "holds " + letter;
  }
}
