package io.proptastic.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** What a failure's message leads with, before proptastic's report. */
class PropertyFailureTest {
  /** An assertion with no message and no stack, as a JIT's fast throw, has nothing to lead with. */
  @Test
  void aFailureWithNothingToSayIsTheReportAlone() {
    var failed = new AssertionError();
    failed.setStackTrace(new StackTraceElement[0]);
    var failure =
        PropertyFailure.of(
            failed,
            "the report",
            "a property failed",
            new PropertyFailure.Counterexample("x = 1", null));
    assertEquals("the report", failure.getMessage());
  }

  /** With colour asked for, the message is painted as proptastic paints its report. */
  @Test
  void aFailureIsPaintedWhenColourIsAskedFor() {
    var report = "sortKeepsSize failed after 2 tries (seed 0x1)\n  shrunk counterexample: x = 1";
    var failed = new AssertionError();
    failed.setStackTrace(new StackTraceElement[0]);
    var color = System.getProperty(Setting.COLOR.property());
    var agent = System.getProperty(Setting.AGENT.property());
    System.setProperty(Setting.COLOR.property(), "always");
    System.setProperty(Setting.AGENT.property(), "0");
    try {
      var failure =
          PropertyFailure.of(
              failed,
              report,
              "a property failed",
              new PropertyFailure.Counterexample("x = 1", null));
      assertEquals(Colour.paint(report), failure.getMessage());
      assertNotEquals(report, failure.getMessage());
    } finally {
      putBack(Setting.COLOR, color);
      putBack(Setting.AGENT, agent);
    }
  }

  private static void putBack(Setting setting, @Nullable String was) {
    if (was == null) {
      System.clearProperty(setting.property());
    } else {
      System.setProperty(setting.property(), was);
    }
  }
}
