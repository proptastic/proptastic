package io.proptastic;

import org.jspecify.annotations.Nullable;

/**
 * Where {@code answer(…)} puts a step's answer: a slot for the step running on this thread, open
 * while it runs. Outside a step on threads, or one at a time while a run is checked, nothing hears
 * it.
 */
final class Answers {
  private static final ThreadLocal<@Nullable Slot> CURRENT = new ThreadLocal<>();

  private Answers() {}

  /** The answer of one step, once it gives one. */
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

  /** The running step's answer is {@code value}; the last given wins. */
  static void give(@Nullable Object value) {
    var slot = CURRENT.get();
    if (slot != null) {
      slot.given = true;
      slot.value = value;
    }
  }
}
