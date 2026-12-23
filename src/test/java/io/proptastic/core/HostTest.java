package io.proptastic.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

  /**
   * Failsafe's rerun runs none of Surefire's tests, which {@code verify} runs first: a failing one
   * would stop the build before the property ran.
   */
  @Test
  void failsafesRerunRunsNoUnitTests() {
    assertEquals(
        "./mvnw verify -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false"
            + " -Dit.test='SortIT#sorts'",
        Host.maven("./mvnw", "SortIT#sorts", true));
    assertEquals("mvn test -Dtest='SortTest#sorts'", Host.maven("mvn", "SortTest#sorts", false));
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
        Host.rerun(command, "0x5eed", Map.of()));
    assertEquals(Host.command(caller, null), Host.command(caller, "proptastic-2"));
    assertEquals(
        "PROPTASTIC_SEED=0x5eed ./gradlew test --tests 'HostTest.it'",
        Host.rerun("./gradlew test --tests 'HostTest.it'", "0x5eed", Map.of()));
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
    assertEquals(gradle + " -Pproptastic.seed=0x5eed", Host.rerun(gradle, "0x5eed", Map.of()));
    var maven = Host.command(caller, "./mvnw -pl core proptastic:run -Dproptastic.").orElseThrow();
    assertEquals(maven + " -Dproptastic.seed=0x5eed", Host.rerun(maven, "0x5eed", Map.of()));
    assertEquals(Host.command(caller, null), Host.command(caller, "-Pproptastic."));
  }

  /** The settings a failure at try 6,865 of 20,000 was found under (decision 142). */
  private static final Map<String, String> SHAPED =
      Map.of(
          "PROPTASTIC_TRIES", "20000",
          "PROPTASTIC_PROFILE", "Nightly",
          "PROPTASTIC_CERTAINTY", "0.001",
          "PROPTASTIC_INCOMPLETE", "fail");

  /**
   * A run that set its tries is rerun with them, or a failure at try 6,865 of 20,000 is never
   * reached: on the host's line each setting that shaped the run is a variable after the seed.
   */
  @Test
  void aHostsLineKeepsTheSettingsThatShapedTheRun() {
    var gradle = "./gradlew test --tests 'HostTest.it'";
    assertEquals(
        "PROPTASTIC_SEED=0x5eed PROPTASTIC_TRIES=20000 " + gradle,
        Host.rerun(gradle, "0x5eed", Map.of("PROPTASTIC_TRIES", "20000")));
    assertEquals(
        "PROPTASTIC_SEED=0x5eed PROPTASTIC_TRIES=20000 PROPTASTIC_PROFILE=nightly"
            + " PROPTASTIC_CERTAINTY=0.001 PROPTASTIC_INCOMPLETE=fail "
            + gradle,
        Host.rerun(gradle, "0x5eed", SHAPED));
  }

  /**
   * The CLI's and a plugin's lines take the tries and the profile as options, the rest as
   * variables.
   */
  @Test
  void theCommandsLinesTakeTheTriesAndTheProfileAsOptions() {
    var cli = "proptastic run --only='io.proptastic.core.HostTest#it()'";
    assertEquals(
        cli + " --seed=0x5eed --tries=20000",
        Host.rerun(cli, "0x5eed", Map.of("PROPTASTIC_TRIES", "20000")));
    assertEquals(
        "PROPTASTIC_CERTAINTY=0.001 PROPTASTIC_INCOMPLETE=fail "
            + cli
            + " --seed=0x5eed --tries=20000 --profile=nightly",
        Host.rerun(cli, "0x5eed", SHAPED));
    var gradle =
        "./gradlew :core:proptasticRun -Pproptastic.only='io.proptastic.core.HostTest#it()'";
    assertEquals(
        "PROPTASTIC_CERTAINTY=0.001 PROPTASTIC_INCOMPLETE=fail "
            + gradle
            + " -Pproptastic.seed=0x5eed -Pproptastic.tries=20000 -Pproptastic.profile=nightly",
        Host.rerun(gradle, "0x5eed", SHAPED));
    var maven =
        "./mvnw -pl core proptastic:run -Dproptastic.only='io.proptastic.core.HostTest#it()'";
    assertEquals(
        maven + " -Dproptastic.seed=0x5eed -Dproptastic.tries=0",
        Host.rerun(maven, "0x5eed", Map.of("PROPTASTIC_TRIES", "0")));
  }

  /**
   * What the seed reproduces without is left out: the budget, shrinking, redraws, the corpus's
   * directory; and a blank setting, which counts as not set.
   */
  @Test
  void settingsTheSeedDoesntNeedAreLeftOut() {
    var gradle = "./gradlew test --tests 'HostTest.it'";
    assertEquals(
        "PROPTASTIC_SEED=0x5eed " + gradle,
        Host.rerun(
            gradle,
            "0x5eed",
            Map.of(
                "PROPTASTIC_BUDGET", "2s",
                "PROPTASTIC_SHRINK", "false",
                "PROPTASTIC_REDRAWS", "0",
                "PROPTASTIC_CORPUS", "/tmp/ci-corpus",
                "PROPTASTIC_TRIES", "  ")));
  }

  /** A value the shell would split or expand is quoted, so the line runs as printed. */
  @Test
  void aValueTheShellWouldReadOtherwiseIsQuoted() {
    var gradle = "./gradlew test --tests 'HostTest.it'";
    assertEquals(
        "PROPTASTIC_SEED=0x5eed PROPTASTIC_CERTAINTY='1e-3 $x'\\''' " + gradle,
        Host.rerun(gradle, "0x5eed", Map.of("PROPTASTIC_CERTAINTY", " 1e-3 $x' ")));
  }

  /** Only the profile is read in any case: another setting goes on the line as it was given. */
  @Test
  void aSettingButTheProfileKeepsTheCaseItWasGivenIn() {
    var gradle = "./gradlew test --tests 'HostTest.it'";
    assertEquals(
        "PROPTASTIC_SEED=0x5eed PROPTASTIC_CERTAINTY=1E-3 " + gradle,
        Host.rerun(gradle, "0x5eed", Map.of("PROPTASTIC_CERTAINTY", "1E-3")));
  }

  /** Under Surefire, outside Gradle's worker, the rerun is Maven's, the test by its method. */
  @Test
  void surefiresRerunRunsTheTestByItsMethod() {
    var caller = new Caller(HostTest.class, "it", "it()", Optional.of("it"));
    var classPath =
        String.join(File.pathSeparator, "target/test-classes", "target/classes", "x.jar");
    var before = new LinkedHashMap<String, Optional<String>>();
    for (var property : List.of(GradleWorker.WORKER, "surefire.test.class.path")) {
      before.put(property, Optional.ofNullable(System.getProperty(property)));
    }
    System.clearProperty(GradleWorker.WORKER);
    System.setProperty("surefire.test.class.path", classPath);
    try {
      assertEquals(Optional.of("mvn test -Dtest='HostTest#it'"), Host.command(caller, null));
    } finally {
      before.forEach((property, value) ->
          value.ifPresentOrElse(
              was -> System.setProperty(property, was), () -> System.clearProperty(property)));
    }
  }
}
