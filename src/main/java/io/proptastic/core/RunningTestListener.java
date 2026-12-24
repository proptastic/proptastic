package io.proptastic.core;

import io.proptastic.Internal;
import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.support.descriptor.MethodSource;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestIdentifier;

/**
 * Hears from JUnit's Platform, which runs JUnit's tests and Spock's, which class each test runs in.
 * The Platform finds it by its service file, so a project sets nothing up; without the Platform, or
 * with proptastic on the module path, nothing loads it.
 */
@Internal
public final class RunningTestListener implements TestExecutionListener {
  /** The Platform makes one. */
  public RunningTestListener() {}

  @Override
  public void executionStarted(TestIdentifier test) {
    test.getSource()
        .filter(MethodSource.class::isInstance)
        .map(MethodSource.class::cast)
        .ifPresent(source -> RunningTest.started(source.getClassName()));
  }

  @Override
  public void executionFinished(TestIdentifier test, TestExecutionResult result) {
    if (test.getSource().filter(MethodSource.class::isInstance).isPresent()) {
      RunningTest.finished();
    }
  }
}
