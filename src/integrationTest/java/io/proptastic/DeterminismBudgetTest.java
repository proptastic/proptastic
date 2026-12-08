package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.proptastic.core.Settings;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * {@code nondeterministic} and the run's budget: the tries run again only while it lasts.
 *
 * <p>Its tries sleep, so it's in the integration tier; DeterminismTest has the rest.
 */
class DeterminismBudgetTest {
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

  @Test
  void aBudgetLeftRunsTheTriesAgainAndOneRunOutDoesnt() {
    try {
      System.setProperty(Settings.BUDGET, "1h");
      var calls = new AtomicInteger();
      forAll(integers()).seed(0x5eedL).tries(100).check(number -> calls.incrementAndGet());
      assertEquals(110, calls.get());
      System.setProperty(Settings.BUDGET, "20ms");
      calls.set(0);
      var said =
          stderr(
              () ->
                  forAll(integers())
                      .seed(0x5eedL)
                      .tries(1_000)
                      .check(
                          number -> {
                            calls.incrementAndGet();
                            Thread.sleep(2);
                          }));
      // only the tries the budget let run: "passed 9 of 1,000 tries before its budget …"
      var passed = Pattern.compile("passed ([\\d,]+) of").matcher(said);
      assertThat(passed.find()).as(said).isTrue();
      assertEquals(Integer.parseInt(passed.group(1).replace(",", "")), calls.get());
    } finally {
      System.clearProperty(Settings.BUDGET);
    }
  }
}
