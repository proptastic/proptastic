package io.proptastic.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The command that reruns a test, from what its build tool leaves in the test JVM. */
class HostTest {
  /** Gradle's worker works in {@code build/tmp/<task>/work}: the rerun runs that task. */
  @Test
  void aGradleWorkerNamesItsTask() {
    assertEquals(Optional.of("docsTest"), Host.task("/repo/build/tmp/docsTest/work"));
    assertEquals(Optional.of("test"), Host.task("/repo/sub/build/tmp/test/work"));
    assertEquals(Optional.empty(), Host.task("/somewhere/else"));
    assertEquals(Optional.empty(), Host.task(null));
  }

  /** Failsafe tests the project's jar; Surefire, its classes. */
  @Test
  void failsafeIsToldFromSurefireByWhatItTests() {
    var surefire =
        String.join(File.pathSeparator, "target/test-classes", "target/classes", "x.jar");
    var failsafe =
        String.join(File.pathSeparator, "target/test-classes", "target/app-1.0.jar", "x.jar");
    assertFalse(Host.failsafe(surefire));
    assertTrue(Host.failsafe(failsafe));
    assertFalse(Host.failsafe(""));
  }

  /** This build's own worker runs this test under {@code test}. */
  @Test
  void thisWorkersRerunNamesItsTask() {
    var command =
        Host.command(new Caller(HostTest.class, "it", "it()", Optional.of("it"))).orElseThrow();
    assertTrue(command.contains(" test --tests 'HostTest.it'"), command);
  }
}
