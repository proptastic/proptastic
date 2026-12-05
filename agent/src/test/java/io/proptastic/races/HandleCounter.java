package io.proptastic.races;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;

/**
 * 7. A lost update through a VarHandle: the count read, then set, with no field read or write in
 * the code to switch at, only the handle's calls; and the same count taken by compare-and-set.
 */
public final class HandleCounter {
  private static final VarHandle COUNT;

  static {
    try {
      COUNT = MethodHandles.lookup().findVarHandle(HandleCounter.class, "count", int.class);
    } catch (ReflectiveOperationException e) {
      throw new ExceptionInInitializerError(e);
    }
  }

  @SuppressWarnings("UnusedVariable") // read and written through COUNT
  private volatile int count;

  public void increment() {
    var seen = (int) COUNT.getVolatile(this);
    COUNT.setVolatile(this, seen + 1);
  }

  public void incrementByCompareAndSet() {
    int seen;
    do {
      seen = (int) COUNT.getVolatile(this);
    } while (!COUNT.compareAndSet(this, seen, seen + 1));
  }

  @Override
  public String toString() {
    return "count " + (int) COUNT.getVolatile(this);
  }
}
