package io.proptastic.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The command that reruns a test, from what its build tool leaves in the test JVM. */
class HostTest {
  @TempDir Path dir;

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

  /** A worker of this build's {@code test} task reruns a test with that task. */
  @Test
  void thisWorkersRerunNamesItsTask() {
    GradleWorker.run(
        "test",
        () -> {
          var caller = new Caller(HostTest.class, "it", "it()", Optional.of("it"));
          var command = Host.command(caller).orElseThrow();
          assertTrue(command.contains(" test --tests 'HostTest.it'"), command);
        });
  }

  /** A Gradle worker leaves the JVM's properties as it found them once its code has run. */
  @Test
  void aGradleWorkerLeavesThePropertiesAsItFoundThem() {
    var worker = System.getProperty(GradleWorker.WORKER);
    var workDirectory = System.getProperty(GradleWorker.WORK_DIRECTORY);
    GradleWorker.run("docsTest", () -> assertEquals(Optional.of("docsTest"), Host.task()));
    assertEquals(worker, System.getProperty(GradleWorker.WORKER));
    assertEquals(workDirectory, System.getProperty(GradleWorker.WORK_DIRECTORY));
  }

  /**
   * A worker works in its project's directory; the line runs from the build's root, where the
   * settings file is, with the wrapper when the root has one, and the project's path before the
   * task when it isn't the root.
   */
  @Test
  void aGradleLineRunsFromTheRootWithTheWrapperAndTheProjectsPath() throws IOException {
    var single = build("rootProject.name = \"app\"\n", "settings.gradle.kts");
    assertEquals("gradle test", Host.gradle(single, "test"));
    Files.writeString(single.resolve("gradlew"), "");
    assertEquals("./gradlew test", Host.gradle(single, "test"));

    var multi = build("include(\"api\", \"libs:core\")\n", "settings.gradle.kts");
    var api = Files.createDirectories(multi.resolve("api"));
    var core = Files.createDirectories(multi.resolve("libs/core"));
    assertEquals("gradle :api:test", Host.gradle(api, "test"));
    assertEquals("gradle :libs:core:docsTest", Host.gradle(core, "docsTest"));
    Files.writeString(multi.resolve("gradlew"), "");
    assertEquals("./gradlew :api:test", Host.gradle(api, "test"));
    assertEquals("./gradlew :libs:core:test", Host.gradle(core, "test"));
  }

  /** A project whose directory the settings name, as this build names its own, by its path. */
  @Test
  void aProjectInADirectoryOfItsOwnNameIsNamedByItsPath() throws IOException {
    var kotlin =
        build(
            """
            include("proptastic-agent")
            project(":proptastic-agent").projectDir = file("agent")
            """,
            "settings.gradle.kts");
    var agent = Files.createDirectories(kotlin.resolve("agent"));
    assertEquals("gradle :proptastic-agent:test", Host.gradle(agent, "test"));
    var groovy =
        build(
            "include ':web'\nproject(':web').projectDir = new File(settingsDir, 'front/web')\n",
            "settings.gradle");
    var web = Files.createDirectories(groovy.resolve("front/web"));
    assertEquals("gradle :web:test", Host.gradle(web, "test"));
  }

  /** A folder of its own under the test's temporary one, holding a settings file saying this. */
  private Path build(String settings, String file) throws IOException {
    var root = Files.createTempDirectory(dir, "build");
    Files.writeString(root.resolve(file), settings);
    return root;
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
