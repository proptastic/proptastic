package io.proptastic.gradle;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.regex.Pattern;
import org.gradle.testkit.runner.TaskOutcome;
import org.junit.jupiter.api.Test;

/**
 * {@code proptasticExample} in real builds, through TestKit: a counterexample listed, pinned in the
 * property's chain and checked by the build, taken out again; and a pinned line that doesn't
 * compile taken out once the build fails.
 */
class ProptasticExampleTest {
  private static final String SMALL =
      """
      import static io.proptastic.Proptastic.*;
      import static org.junit.jupiter.api.Assertions.assertTrue;

      import org.junit.jupiter.api.Test;

      class SmallTest {
        @Test
        void smallNumbersOnly() {
          forAll(integers())
              .check(number -> assertTrue(number < 10, "small"));
        }
      }
      """;

  private static final Pattern ID = Pattern.compile("c[0-9a-f]{8}");

  private static Path project(String name) throws IOException {
    var project = ProptasticPluginTest.project(name, "", Map.of("SmallTest.java", SMALL));
    ProptasticPluginTest.gradle(project, "proptasticRun", "-Pproptastic.seed=0x5eed")
        .buildAndFail();
    return project;
  }

  private static String source(Path project) throws IOException {
    return Files.readString(project.resolve("src/test/java/SmallTest.java"));
  }

  @Test
  void aCounterexampleIsListedPinnedCheckedAndTakenOutAgain() throws IOException {
    var project = project("example");
    var listed = ProptasticPluginTest.gradle(project, "proptasticExample").build();
    assertThat(listed.task(":test").getOutcome()).isEqualTo(TaskOutcome.SKIPPED);
    var matched = ID.matcher(listed.getOutput());
    assertThat(matched.find()).as(listed.getOutput()).isTrue();
    var id = matched.group();
    assertThat(listed.getOutput())
        .contains("  " + id + "  SmallTest#smallNumbersOnly  number = 10")
        .contains("             pin it: .example(10)")
        .contains(
            " Next: gradle proptasticExample -Pproptastic.id="
                + id
                + " · or propose: gradle proptasticExample -Pproptastic.id="
                + id
                + " -Pproptastic.propose -Pproptastic.reason=\"<why>\"");
    var pinned =
        ProptasticPluginTest.gradle(project, "proptasticExample", "-Pproptastic.id=" + id)
            .withEnvironment(local())
            .build();
    assertThat(pinned.task(":test").getOutcome()).isEqualTo(TaskOutcome.SUCCESS);
    assertThat(pinned.getOutput())
        .contains(
            "pinned " + id + " in src/test/java/SmallTest.java:10, SmallTest#smallNumbersOnly:")
        .contains("  .example(10).via(\"proptastic: " + id + "\")")
        .contains(
            "and gradle proptasticRun -Pproptastic.only='SmallTest#smallNumbersOnly()'"
                + " -Pproptastic.replay still fails on it, as saved")
        .contains("  gradle proptasticExample -Pproptastic.id=" + id + " -Pproptastic.remove");
    assertThat(source(project))
        .contains(
            "    forAll(integers())\n        .example(10).via(\"proptastic: "
                + id
                + "\")\n        .check(");
    var removed =
        ProptasticPluginTest.gradle(
                project, "proptasticExample", "-Pproptastic.id=" + id, "-Pproptastic.remove")
            .build();
    assertThat(removed.getOutput())
        .contains("took out the line pinning " + id + ", src/test/java/SmallTest.java:10:");
    assertThat(source(project)).isEqualTo(SMALL);
  }

  @Test
  void aPinnedLineThatDoesntCompileIsTakenOutOnceTheBuildFails() throws IOException {
    var project = project("example-compile");
    var listed = ProptasticPluginTest.gradle(project, "proptasticExample").build().getOutput();
    var matched = ID.matcher(listed);
    assertThat(matched.find()).isTrue();
    var id = matched.group();
    ProptasticPluginTest.gradle(
            project,
            "proptasticExample",
            "-Pproptastic.id=" + id,
            "-Pproptastic.propose",
            "-Pproptastic.reason=small numbers only")
        .build();
    var proposals = project.resolve(".proptastic/proposals.yaml");
    Files.writeString(
        proposals,
        Files.readString(proposals).replace("pin: '.example(10)'", "pin: '.example(\"ten\")'"));
    var failed =
        ProptasticPluginTest.gradle(
                project, "proptasticExample", "-Pproptastic.id=" + id, "-Pproptastic.accept")
            .withEnvironment(local())
            .buildAndFail();
    assertThat(failed.task(":compileTestJava").getOutcome()).isEqualTo(TaskOutcome.FAILED);
    assertThat(failed.getOutput())
        .contains(
            "proptastic: the line pinning "
                + id
                + " in src/test/java/SmallTest.java didn't compile, or the build failed before the"
                + " property ran, so it was taken out again.");
    assertThat(source(project)).isEqualTo(SMALL);
    assertThat(Files.readString(proposals)).contains("- id: " + id);
  }

  /** The test's own environment, with {@code CI} set. */
  private static Map<String, String> ci() {
    var environment = new java.util.HashMap<>(System.getenv());
    environment.put("CI", "true");
    return environment;
  }

  /** The test's own environment without {@code CI}, which refuses a pin, as CI sets it. */
  private static Map<String, String> local() {
    var environment = new java.util.HashMap<>(System.getenv());
    environment.remove("CI");
    return environment;
  }

  @Test
  void ciIsRefusedAPin() throws IOException {
    var project = project("example-ci");
    var listed = ProptasticPluginTest.gradle(project, "proptasticExample").build().getOutput();
    var matched = ID.matcher(listed);
    assertThat(matched.find()).isTrue();
    var refused =
        ProptasticPluginTest.gradle(
                project, "proptasticExample", "-Pproptastic.id=" + matched.group())
            .withEnvironment(ci())
            .buildAndFail();
    assertThat(refused.getOutput())
        .contains("CI is set, and CI doesn't edit source")
        .contains("-Pproptastic.propose -Pproptastic.reason=\"<why>\"");
    assertThat(source(project)).isEqualTo(SMALL);
  }
}
