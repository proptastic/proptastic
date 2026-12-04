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

  /**
   * {@code PROPTASTIC_COMMANDS=proptastic}: the CLI's line, by the manifest's id, the seed an
   * option; any other value leaves the host's own, the seed before it.
   */
  @Test
  void theClisCommandsRerunByTheManifestsId() {
    var caller = new Caller(HostTest.class, "it", "it()", Optional.of("it"));
    var command = Host.command(caller, "proptastic").orElseThrow();
    assertEquals("proptastic run --only='io.proptastic.core.HostTest#it()'", command);
    assertEquals(
        "proptastic run --only='io.proptastic.core.HostTest#it()' --seed=0x5eed",
        Host.rerun(command, "0x5eed"));
    assertEquals(Host.command(caller, null), Host.command(caller, "proptastic-2"));
    assertEquals(
        "PROPTASTIC_SEED=0x5eed ./gradlew test --tests 'HostTest.it'",
        Host.rerun("./gradlew test --tests 'HostTest.it'", "0x5eed"));
  }

  /**
   * A plugin's command and its option prefix: the plugin's line, by the manifest's id, the seed an
   * option of its own (decision 102).
   */
  @Test
  void aPluginsCommandsRerunAsItsOwnTask() {
    var caller = new Caller(HostTest.class, "it", "it()", Optional.of("it"));
    var gradle = Host.command(caller, "./gradlew :core:proptasticRun -Pproptastic.").orElseThrow();
    assertEquals(
        "./gradlew :core:proptasticRun -Pproptastic.only='io.proptastic.core.HostTest#it()'",
        gradle);
    assertEquals(gradle + " -Pproptastic.seed=0x5eed", Host.rerun(gradle, "0x5eed"));
    var maven = Host.command(caller, "./mvnw -pl core proptastic:run -Dproptastic.").orElseThrow();
    assertEquals(maven + " -Dproptastic.seed=0x5eed", Host.rerun(maven, "0x5eed"));
    assertEquals(Host.command(caller, null), Host.command(caller, "-Pproptastic."));
  }
}
