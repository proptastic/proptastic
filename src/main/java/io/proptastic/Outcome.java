package io.proptastic;

import io.proptastic.core.Show;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * How a step on a thread ended, which the steps one at a time must end the same way: the answer it
 * recorded with {@code record(…)}, skipped, threw, or done with nothing to say.
 *
 * @param how {@code answer}, {@code skipped}, {@code threw} or {@code done}
 * @param value the answer, or the type of what it threw
 */
record Outcome(String how, @Nullable Object value) {
  static final Outcome DONE = new Outcome("done", null);
  static final Outcome SKIPPED = new Outcome("skipped", null);

  static Outcome answer(@Nullable Object value) {
    return new Outcome("answer", value);
  }

  static Outcome threw(Throwable thrown) {
    return new Outcome("threw", thrown.getClass().getSimpleName());
  }

  /** {@code true}, {@code skipped}, {@code threw IllegalStateException}; empty when just done. */
  String shown() {
    return switch (how) {
      case "answer" -> value == null ? "null" : Show.of(value);
      case "threw" -> "threw " + Objects.requireNonNull(value);
      case "skipped" -> "skipped";
      default -> "";
    };
  }

  /** {@code withdraw(60) → true}, or the step alone when it was just done. */
  String after(String step) {
    var shown = shown();
    return shown.isEmpty() ? step : step + " → " + shown;
  }

  /**
   * Takes {@code drawn} on {@code state}, its handles from {@code pool}: how it ended. A step's own
   * assertion failing, or anything the host must see (an aborted test, the JVM's errors), is
   * thrown.
   */
  static <S> Outcome take(Script<S> script, Script.Drawn drawn, S state, Pool pool)
      throws Throwable {
    var kind = script.kind(drawn);
    var arguments = script.takeable(drawn, state, pool);
    if (arguments.isEmpty()) {
      return SKIPPED;
    }
    var slot = Recorded.open();
    pool.open();
    try {
      kind.body().take(state, arguments.get());
      return slot.given ? answer(slot.value) : DONE;
    } catch (Source.Rejected rejected) {
      // assume(…) on the step's arguments: skipped, as when its precondition doesn't hold
      return SKIPPED;
    } catch (AssertionError | Abandoned thrown) {
      throw thrown;
    } catch (Throwable thrown) {
      if (Script.unwrapped(thrown)) {
        throw thrown;
      }
      return threw(thrown);
    } finally {
      Recorded.close();
      pool.close();
    }
  }
}
