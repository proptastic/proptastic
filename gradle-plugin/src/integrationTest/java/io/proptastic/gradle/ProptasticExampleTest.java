package io.proptastic.gradle;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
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

  /** A comparator and an equals that break their laws, each property's chain on one line. */
  private static final String LAWS =
      """
      import static io.proptastic.Proptastic.*;

      import java.util.Comparator;
      import org.junit.jupiter.api.Test;

      class LawsTest {
        static final Comparator<Integer> BY_PRIORITY = (x, y) -> x < y ? -1 : 1;

        record Loose(int value) {
          @Override
          public boolean equals(Object other) {
            return other instanceof Loose;
          }

          @Override
          public int hashCode() {
            return value;
          }
        }

        @Test
        void priorityIsAnOrder() {
          forAll(integers()).checkOrdering(BY_PRIORITY);
        }

        @Test
        void looseIsAnEquality() {
          forAll(integers().map(Loose::new)).checkEquals();
        }
      }
      """;

  /** A listed counterexample: its id, its property's method and its pin line. */
  private static final Pattern LISTED =
      Pattern.compile(
          "  (c[0-9a-f]{8})  LawsTest#(\\w+)  [^\\n]*\\n\\s+pin it: (\\.example\\([^\\n]*\\))\\n");

  private static Path project(String name) throws IOException {
    var project = ProptasticPluginTest.project(name, "", Map.of("SmallTest.java", SMALL));
    ProptasticPluginTest.gradle(project, "proptasticRun", "-Pproptastic.seed=0x5eed")
        .buildAndFail();
    return project;
  }

  private static String source(Path project) throws IOException {
    return source(project, "SmallTest.java");
  }

  private static String source(Path project, String name) throws IOException {
    return Files.readString(project.resolve("src/test/java").resolve(name));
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
  void aThreeValueCounterexampleIsPinnedInAChainTheLawsEnd() throws IOException {
    var project = ProptasticPluginTest.project("example-laws", "", Map.of("LawsTest.java", LAWS));
    ProptasticPluginTest.gradle(project, "proptasticRun", "-Pproptastic.seed=0x5eed")
        .buildAndFail();
    var listed = ProptasticPluginTest.gradle(project, "proptasticExample").build().getOutput();
    var pins = new java.util.TreeMap<String, List<String>>();
    for (var matched = LISTED.matcher(listed); matched.find(); ) {
      pins.put(matched.group(2), List.of(matched.group(1), matched.group(3)));
    }
    assertThat(pins).as(listed).containsOnlyKeys("looseIsAnEquality", "priorityIsAnOrder");
    var expected = LAWS;
    // the lower first, as a pin moves the lines below it from where the manifest says they are
    var chains =
        List.of(
            List.of("looseIsAnEquality", "forAll(integers().map(Loose::new))", ".checkEquals();"),
            List.of("priorityIsAnOrder", "forAll(integers())", ".checkOrdering(BY_PRIORITY);"));
    for (var chain : chains) {
      var id = pins.get(chain.get(0)).get(0);
      var pin = pins.get(chain.get(0)).get(1);
      assertThat(pin).startsWith(".example(/* a */ ").contains(", /* b */ ", ", /* c */ ");
      var pinned =
          ProptasticPluginTest.gradle(project, "proptasticExample", "-Pproptastic.id=" + id)
              .withEnvironment(local())
              .build();
      assertThat(pinned.getOutput())
          .contains("pinned " + id + " in src/test/java/LawsTest.java:")
          .contains("  " + pin + ".via(\"proptastic: " + id + "\")")
          .contains("still fails on it, as saved");
      var via = ".via(\"proptastic: " + id + "\")";
      // past 100 columns, the .via(…) goes on a line of its own, as google-java-format puts it
      var lines = ("        " + pin + via).length() > 100 ? pin + "\n        " + via : pin + via;
      expected =
          expected.replace(
              "    " + chain.get(1) + chain.get(2) + "\n",
              "    " + chain.get(1) + "\n        " + lines + "\n        " + chain.get(2) + "\n");
      assertThat(source(project, "LawsTest.java")).isEqualTo(expected);
    }
    for (var pinned : pins.values()) {
      ProptasticPluginTest.gradle(
              project,
              "proptasticExample",
              "-Pproptastic.id=" + pinned.get(0),
              "-Pproptastic.remove")
          .build();
    }
    assertThat(source(project, "LawsTest.java"))
        .isEqualTo(
            LAWS.replace(").checkOrdering(", ")\n        .checkOrdering(")
                .replace(").checkEquals(", ")\n        .checkEquals("));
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
