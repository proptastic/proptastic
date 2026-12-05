package io.proptastic;

import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * Where a thread that didn't come back to a point is blocked, when it's in a call into {@code
 * java.util.concurrent} proptastic doesn't schedule: {@code CountDownLatch.await}. The call is the
 * last concurrent frame before the code that made it, past the JDK's own frames and {@code
 * Points}'.
 */
final class Blocked {
  private static final String CONCURRENT = "java.util.concurrent.";

  private Blocked() {}

  /** The concurrent call a thread {@code state} at {@code trace} waits in, if it waits in one. */
  static Optional<String> in(Thread.State state, StackTraceElement[] trace) {
    if (state != Thread.State.WAITING && state != Thread.State.TIMED_WAITING) {
      return Optional.empty();
    }
    @Nullable StackTraceElement called = null;
    for (var frame : trace) {
      var type = frame.getClassName();
      if (!library(type)) {
        return Optional.ofNullable(called).map(Blocked::shown);
      }
      if (type.startsWith(CONCURRENT)) {
        called = frame;
      }
    }
    return Optional.empty();
  }

  /** Whether {@code type} is the JDK's, or the {@code Points} rewritten code calls through. */
  private static boolean library(String type) {
    return type.startsWith("java.")
        || type.startsWith("jdk.")
        || type.startsWith("sun.")
        || type.equals(Points.class.getName());
  }

  /** {@code CountDownLatch.await}. */
  private static String shown(StackTraceElement frame) {
    var type = frame.getClassName();
    return type.substring(type.lastIndexOf('.') + 1).replace('$', '.')
        + "."
        + frame.getMethodName();
  }
}
