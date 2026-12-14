package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/**
 * {@code slow} (decision 46): a run whose first 100 tries took over a second to draw says so on
 * stderr, and passes.
 *
 * <p>Its draws sleep, so it's in the integration tier; HealthTest has the rest.
 */
class SlowDrawingTest {
  private static String stderr(Runnable run) {
    var err = new ByteArrayOutputStream();
    var was = System.err;
    System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
    try {
      run.run();
    } finally {
      System.setErr(was);
    }
    return err.toString(StandardCharsets.UTF_8);
  }

  /** {@code number}, after a sleep long enough that drawing 100 takes over a second. */
  private static int slowly(int number) {
    try {
      Thread.sleep(12);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    }
    return number;
  }

  @Test
  void drawingSlowlyWarnsOnStderrNamingTheSeed() {
    var said =
        stderr(() ->
            forAll(integers().map(SlowDrawingTest::slowly))
                .seed(0x5eedL)
                .tries(100)
                .check(number -> {}));
    assertThat(said)
        .startsWith(
            "proptastic: drawingSlowlyWarnsOnStderrNamingTheSeed drew slowly (seed 0x5eed)\n"
                + "  ! slow: drawing the first 100 tries' values took ")
        .contains("\n  ! look for costly work in map, filter or flatMap: do it once, outside the")
        .contains("\n  ! or say why it's fine: .allow(\"slow\", \"…\")");
  }
}
