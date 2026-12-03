package io.proptastic.races;

/** 4. A deadlock through synchronized: each move locks its two books in the order given. */
// snippet: plain-transfers
public final class Transfers {
  private final Object london = new Object();
  private final Object newYork = new Object();
  private long moved;

  public void move(boolean fromLondon) {
    var first = fromLondon ? london : newYork;
    var second = fromLondon ? newYork : london;
    synchronized (first) {
      synchronized (second) {
        moved++;
      }
    }
  }

  // end snippet

  @Override
  public String toString() {
    synchronized (london) {
      return "moved " + moved;
    }
  }
}
