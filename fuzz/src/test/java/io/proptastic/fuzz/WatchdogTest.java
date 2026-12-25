package io.proptastic.fuzz;

import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.Fuzzing;
import io.proptastic.core.TypedChoices;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/** Which input the watchdog says has hung. */
class WatchdogTest {
  private static final TypedChoices DRAWN = TypedChoices.of(new long[] {7}, new long[] {9});

  /** The input that has run for {@code millis}. */
  private static Optional<Fuzzing.Running> runningFor(long millis) {
    return Optional.of(
        new Fuzzing.Running(DRAWN, System.nanoTime() - TimeUnit.MILLISECONDS.toNanos(millis)));
  }

  @Test
  void anInputPastItsLimitIsNamedByItsChoices() {
    assertThat(Watchdog.overdue(() -> runningFor(1_000), 500)).contains(DRAWN.text());
  }

  @Test
  void anInputWithinItsLimitIsLeftToRun() {
    assertThat(Watchdog.overdue(() -> runningFor(0), 60_000)).isEmpty();
    assertThat(Watchdog.overdue(Optional::empty, 0)).isEmpty();
  }

  /** The search draws as its choices are copied, so a copy can throw: the watchdog lives on. */
  @Test
  void aCopyThatThrowsNamesNoInput() {
    assertThat(
            Watchdog.overdue(
                () -> {
                  throw new IllegalArgumentException("4 values but 8 bounds");
                },
                0))
        .isEmpty();
  }
}
