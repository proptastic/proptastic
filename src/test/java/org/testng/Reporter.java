package org.testng;

/** Stands in for TestNG's, which knows the test this thread runs. */
public final class Reporter {
  private static final ThreadLocal<ITestResult> CURRENT = new ThreadLocal<>();

  private Reporter() {}

  /** The test this thread runs, or null. */
  public static ITestResult getCurrentTestResult() {
    return CURRENT.get();
  }

  /** Says this thread runs {@code result}, or none for null. */
  public static void setCurrentTestResult(ITestResult result) {
    CURRENT.set(result);
  }
}
