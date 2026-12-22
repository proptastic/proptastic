package io.proptastic.gradle;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.GradleRunner;
import org.gradle.testkit.runner.TaskOutcome;
import org.junit.jupiter.api.Test;

/**
 * The plugin in real builds, through TestKit: a project of one passing property and one that fails,
 * its tests on the library's jar, run as a reader would run it.
 */
class ProptasticPluginTest {
  private static final String SORT =
      """
      import static io.proptastic.Proptastic.*;
      import static org.junit.jupiter.api.Assertions.assertEquals;

      import java.util.List;
      import java.util.TreeSet;
      import org.junit.jupiter.api.Test;

      class SortTest {
        @Test
        void sortKeepsSize() {
          forAll(lists(integers()))
              .check(xs -> assertEquals(xs.size(), new TreeSet<>(xs).size()));
        }

        @Test
        void sortIsOrdered() {
          forAll(lists(integers()))
              .check(xs -> assertEquals(xs.size(), List.copyOf(xs).size()));
        }
      }
      """;

  /** A build of its own, its build file ending in {@code extra}. */
  private static Path project(String name, String extra) throws IOException {
    return project(name, extra, Map.of("SortTest.java", SORT));
  }

  /** A build of its own, its build file ending in {@code extra}, its tests {@code sources}. */
  static Path project(String name, String extra, Map<String, String> sources) throws IOException {
    var dir = Path.of(System.getProperty("plugin.dir")).resolve(name);
    if (Files.exists(dir)) {
      try (var walk = Files.walk(dir)) {
        for (var path : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
          Files.delete(path);
        }
      }
    }
    Files.createDirectories(dir.resolve("src/test/java"));
    Files.writeString(dir.resolve("settings.gradle.kts"), "rootProject.name = \"" + name + "\"\n");
    var jar = System.getProperty("library.jar").replace("\\", "/");
    var junit = System.getProperty("junit.version");
    Files.writeString(
        dir.resolve("build.gradle.kts"),
        """
        plugins {
            java
            id("io.proptastic")
        }
        repositories { mavenCentral() }
        dependencies {
            testImplementation(files("JAR"))
            testImplementation("org.opentest4j:opentest4j:1.3.0")
            testImplementation(platform("org.junit:junit-bom:JUNIT"))
            testImplementation("org.junit.jupiter:junit-jupiter")
            testRuntimeOnly("org.junit.platform:junit-platform-launcher")
        }
        tasks.test { useJUnitPlatform() }
        """
                .replace("JAR", jar)
                .replace("JUNIT", junit)
            + extra);
    for (var source : sources.entrySet()) {
      var file = dir.resolve("src/test/java").resolve(source.getKey());
      Files.createDirectories(file.getParent());
      Files.writeString(file, source.getValue());
    }
    return dir;
  }

  static GradleRunner gradle(Path project, String... args) {
    var all = new ArrayList<>(List.of(args));
    all.add("--stacktrace");
    // a deprecated API the plugin calls fails here, not in a reader's next Gradle
    all.add("--warning-mode=fail");
    return GradleRunner.create()
        .withTestKitDir(testKit().toFile())
        .withProjectDir(project.toFile())
        .withPluginClasspath()
        .withArguments(all);
  }

  /**
   * TestKit's Gradle home, the build's {@code testkit.dir}: kept between runs, so a test build's
   * dependencies are downloaded once. It may hold only Gradle's caches: a {@code gradle.properties}
   * or an init script there would reach every test build, and its settings with it.
   */
  private static Path testKit() {
    var home = Path.of(System.getProperty("testkit.dir"));
    for (var configuring :
        List.of("gradle.properties", "init.gradle", "init.gradle.kts", "init.d")) {
      if (Files.exists(home.resolve(configuring))) {
        throw new IllegalStateException(
            home.resolve(configuring) + " would configure every test build: take it out");
      }
    }
    return home;
  }

  @Test
  void aFirstRunRegistersThePropertiesAndSaysTheFailureInThePluginsWords() throws IOException {
    var project = project("first", "");
    BuildResult result =
        gradle(project, "proptasticRun", "-Pproptastic.seed=0x5eed").buildAndFail();
    var output = result.getOutput();
    assertThat(output)
        .contains("✗ SortTest#sortKeepsSize  counterexample c")
        .contains("rerun: gradle proptasticRun -Pproptastic.only='SortTest#sortKeepsSize()'")
        .contains(" Properties  ✓ 1 passed · ✗ 1 failed (2)")
        .contains("registered 2 properties; later runs run only those")
        .contains("build/proptastic/report/report.json");
    assertThat(project.resolve("build/proptastic/report/index.html")).exists();
  }

  @Test
  void aPropertyIsChosenByNameAndRunsWithTheSettingsAsked() throws IOException {
    var project = project("only", "proptastic {\n    tries = \"7\"\n}\n");
    gradle(project, "proptasticRun", "-Pproptastic.seed=0x5eed").buildAndFail();
    var built = gradle(project, "proptasticRun", "-Pproptastic.only=sortIsOrdered").build();
    assertThat(built.getOutput())
        .contains(" Properties  ✓ 1 passed (1)")
        .contains("Ran  gradle proptasticRun -Pproptastic.only=sortIsOrdered");
    var json = Files.readString(project.resolve("build/proptastic/report/report.json"));
    assertThat(json).contains("\"tries\": 7");
    var beaten =
        gradle(project, "proptasticRun", "-Pproptastic.only=sortIsOrdered", "-Pproptastic.tries=9")
            .build();
    assertThat(beaten.getOutput()).contains(" Properties  ✓ 1 passed (1)");
    assertThat(Files.readString(project.resolve("build/proptastic/report/report.json")))
        .contains("\"tries\": 9");
  }

  @Test
  void aPatternAndASkipChooseWhatTheTestTaskRuns() throws IOException {
    var project = project("patterns", "");
    gradle(project, "proptasticRun", "-Pproptastic.seed=0x5eed").buildAndFail();
    var built =
        gradle(project, "proptasticRun", "-Pproptastic.only=sort*", "-Pproptastic.skip=*Keeps*")
            .build();
    assertThat(built.getOutput())
        .contains(" Properties  ✓ 1 passed (1)")
        .contains(
            "Ran  gradle proptasticRun -Pproptastic.only='sort*' -Pproptastic.skip='*Keeps*'");
    var nothing = gradle(project, "proptasticRun", "-Pproptastic.skip=*").buildAndFail();
    assertThat(nothing.getOutput()).contains("--skip leaves out every property here, ");
  }

  @Test
  void aSettingChangedRunsTheTestTaskAgain() throws IOException {
    // a failure found on one seed or another mustn't decide whether the task ran
    var project = project("settings", "tasks.test { ignoreFailures = true }\n");
    gradle(project, "test", "-Pproptastic.seed=0x1", "-Pproptastic.tries=3").build();
    var same = gradle(project, "test", "-Pproptastic.seed=0x1", "-Pproptastic.tries=3").build();
    assertThat(same.task(":test").getOutcome())
        .as(same.getOutput())
        .isEqualTo(TaskOutcome.UP_TO_DATE);
    var changed = gradle(project, "test", "-Pproptastic.seed=0x2", "-Pproptastic.tries=3").build();
    assertThat(changed.task(":test").getOutcome()).isEqualTo(TaskOutcome.SUCCESS);
  }

  @Test
  void aNameNoPropertyHasOffersTheCloseOneInThePluginsWords() throws IOException {
    var project = project("unknown", "");
    gradle(project, "proptasticRun", "-Pproptastic.seed=0x5eed").buildAndFail();
    var failed = gradle(project, "proptasticRun", "-Pproptastic.only=sortIsOrderd").buildAndFail();
    assertThat(failed.getOutput())
        .contains("there's no property sortIsOrderd. There's one called sortIsOrdered.")
        .contains("  gradle proptasticRun -Pproptastic.only=sortIsOrdered");
  }

  @Test
  void aClassAddedSinceTheManifestRunsWholeAndRegistersItsProperties() throws IOException {
    var project = project("added", "");
    gradle(project, "proptasticRun", "-Pproptastic.seed=0x5eed").buildAndFail();
    Files.writeString(
        project.resolve("src/test/java/AddedTest.java"),
        """
        import static io.proptastic.Proptastic.*;
        import static org.junit.jupiter.api.Assertions.assertEquals;

        import org.junit.jupiter.api.Test;

        class AddedTest {
          @Test
          void addsZero() {
            forAll(integers()).check(x -> assertEquals(x, x + 0));
          }
        }
        """);
    var output = gradle(project, "proptasticRun").buildAndFail().getOutput();
    assertThat(output).contains("registered 1 new property: AddedTest#addsZero()");
  }

  @Test
  void onlyACancelledBuildSaysWhatItStopped() {
    var cancelled = new org.gradle.api.BuildCancelledException();
    assertThat(Stopping.cancelled(new RuntimeException("task failed", cancelled))).isTrue();
    assertThat(Stopping.cancelled(new RuntimeException("task failed"))).isFalse();
  }

  @Test
  void eachSettingIsAnEntryOfTheExtension() {
    var named = new ArrayList<String>();
    for (var setting : io.proptastic.core.Setting.values()) {
      named.add(setting.env());
    }
    var entries = new ArrayList<String>();
    for (var method : ProptasticExtension.class.getMethods()) {
      if (method.getName().startsWith("get")
          && method.getReturnType().getSimpleName().equals("Property")) {
        var name = method.getName().substring(3);
        entries.add(
            ProptasticPlugin.variable(Character.toLowerCase(name.charAt(0)) + name.substring(1)));
      }
    }
    assertThat(entries).containsExactlyInAnyOrderElementsOf(named);
  }
}
