package io.proptastic;

import org.jspecify.annotations.Nullable;

/**
 * Where {@code record(…)} puts what a step saw: a slot for the step running on this thread, open
 * while it runs. Outside a step on threads, or one at a time while a run is checked, nothing hears
 * it.
 */
final class Recorded {
  private static final ThreadLocal<@Nullable Slot> CURRENT = new ThreadLocal<>();

  private Recorded() {}

  /** What one step recorded, once it records something. */
  static final class Slot {
    boolean given;
    @Nullable Object value;
  }

  /** A slot for the step about to run on this thread. */
  static Slot open() {
    var slot = new Slot();
    CURRENT.set(slot);
    return slot;
  }

  /** The step has run. */
  static void close() {
    CURRENT.remove();
  }

  /** The running step saw {@code value}; the last recorded wins. */
  static void give(@Nullable Object value) {
    var slot = CURRENT.get();
    if (slot != null) {
      slot.given = true;
      slot.value = value;
    }
  }
}
