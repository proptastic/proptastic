package io.proptastic.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
}
