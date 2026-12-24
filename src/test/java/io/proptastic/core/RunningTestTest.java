package io.proptastic.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.annotation.Annotation;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.platform.engine.TestDescriptor;
import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.TestSource;
import org.junit.platform.engine.UniqueId;
import org.junit.platform.engine.support.descriptor.AbstractTestDescriptor;
import org.junit.platform.engine.support.descriptor.ClassSource;
import org.junit.platform.engine.support.descriptor.MethodSource;
import org.junit.platform.launcher.TestIdentifier;
import org.testng.Reporter;

/** Which class a test runs in, as each framework says it. */
class RunningTestTest {
  /** Another framework's mark. */
  @Retention(RetentionPolicy.RUNTIME)
  @interface Checked {}

  /** A test as TestNG marks one, and one another framework runs. */
  abstract static class Purses {
    @org.testng.annotations.Test
    void neverInDebt() {}

    @Checked
    void elsewhere() {}
  }

  static final class Leather extends Purses {}

  private final RunningTestListener listener = new RunningTestListener();

  @AfterEach
  void nothingIsLeft() {
    Reporter.setCurrentTestResult(null);
    RunningTest.finished();
  }

  private static TestIdentifier from(TestSource source) {
    return TestIdentifier.from(
        new AbstractTestDescriptor(UniqueId.root("test", "it"), "it", source) {
          @Override
          public TestDescriptor.Type getType() {
            return TestDescriptor.Type.TEST;
          }
        });
  }

  private static Class<?> running() {
    return RunningTest.of(Purses.class, new Annotation[0]);
  }

  @Test
  void thePlatformsTestNamesItsClassUntilItEnds() {
    var leather = from(MethodSource.from(Leather.class.getName(), "neverInDebt"));
    listener.executionStarted(leather);
    assertThat(running()).isEqualTo(Leather.class);
    // what isn't a method's, a class that ends say, isn't a test's end
    var itsClass = from(ClassSource.from(Leather.class.getName()));
    listener.executionStarted(itsClass);
    listener.executionFinished(itsClass, TestExecutionResult.successful());
    assertThat(running()).isEqualTo(Leather.class);
    listener.executionFinished(leather, TestExecutionResult.successful());
    assertThat(running()).isEqualTo(Purses.class);
  }

  @Test
  void testNgsReporterNamesTheClass() throws NoSuchMethodException {
    var marks = Purses.class.getDeclaredMethod("neverInDebt").getAnnotations();
    assertThat(RunningTest.of(Purses.class, marks)).isEqualTo(Purses.class);
    Reporter.setCurrentTestResult(() -> () -> Leather.class);
    assertThat(RunningTest.of(Purses.class, marks)).isEqualTo(Leather.class);
    // it's asked only of a test it marked
    assertThat(running()).isEqualTo(Purses.class);
    var others = Purses.class.getDeclaredMethod("elsewhere").getAnnotations();
    assertThat(others).hasSize(1);
    assertThat(RunningTest.of(Purses.class, others)).isEqualTo(Purses.class);
    Reporter.setCurrentTestResult(() -> () -> String.class);
    assertThat(RunningTest.of(Purses.class, marks)).isEqualTo(Purses.class);
  }
}
