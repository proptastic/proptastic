package io.proptastic;

import java.time.Duration;

/**
 * How long the kit's schedules wait for a thread that doesn't come back, which is the library's.
 */
public final class StuckAccess {
  private StuckAccess() {}

  /** A thread that doesn't come back in {@code wait} is stuck. */
  public static void after(Duration wait) {
    Schedule.stuckAfter = wait;
  }

  /** As the library has it. */
  public static void reset() {
    Schedule.stuckAfter = Schedule.STUCK;
  }
}
