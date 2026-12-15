package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.core.Choices;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

/**
 * Steps on threads drawn from the state: each step's precondition is checked on the drawing state,
 * the one the first steps left, before its arguments, so a domain can rely on it. Draws runs
 * without taking a thread's step, so no thread runs.
 */
class ThreadsDrawingTest {
  private static final int OPEN = 0;
  private static final int SPEND = 1;

  /** A count of what's been opened; spending draws an amount up to it. */
  static final class Opened {
    long count;
  }

  /**
   * {@code spend}'s domain is empty with nothing opened: only its precondition keeps it drawable.
   */
  private static Threads<Opened> onTwoThreads() {
    var steps =
        steps(Opened::new)
            .step("open", opened -> opened.count++)
            .step(
                "spend",
                fromState(opened -> longs().atLeast(1).atMost(opened.count)),
                (opened, amount) -> {})
            .when(opened -> opened.count > 0);
    return new Threads<>(steps.script(), 2);
  }

  private static List<Threads.Run> drawn(int count) {
    var runs = onTwoThreads().runs();
    var random = new SplittableRandom(1);
    var drawn = new ArrayList<Threads.Run>();
    for (int each = 0; each < count; each++) {
      drawn.add(new Source(Choices.random(random.split())).draw(runs));
    }
    return drawn;
  }

  private static long opened(Threads.Run run) {
    return run.first().stream().filter(step -> step.kind() == OPEN).count();
  }

  private static List<Script.Drawn> onThreads(Threads.Run run) {
    return run.threads().stream().flatMap(List::stream).toList();
  }

  @Test
  void aThreadsStepIsDrawnOnlyWhereItsPreconditionHolds() {
    for (var run : drawn(500)) {
      long opened = opened(run);
      for (var step : onThreads(run)) {
        assertThat(step.taken()).as(run.toString()).isTrue();
        if (step.kind() == SPEND) {
          assertThat(opened).as(run.toString()).isPositive();
          assertThat((Long) step.arguments().get(0)).isBetween(1L, opened);
        }
      }
    }
  }

  /** Not vacuous: a spend on a thread is drawn once the first steps opened something. */
  @Test
  void aThreadsStepIsDrawnWhereItsPreconditionHolds() {
    assertThat(drawn(500))
        .anySatisfy(run ->
            assertThat(onThreads(run))
                .anySatisfy(step -> assertThat(step.kind()).isEqualTo(SPEND)));
  }
}
