package io.proptastic.gradle;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.gradle.testkit.runner.TaskOutcome;
import org.junit.jupiter.api.Test;

/**
 * {@code proptasticExplain} in real builds, through TestKit: what the last run left, said as {@code
 * proptastic explain} says it, each command it offers the build's own.
 */
class ProptasticExplainTest {
  private static final String HOLDS =
      """
      import static io.proptastic.Proptastic.*;
      import static org.junit.jupiter.api.Assertions.assertTrue;

      import org.junit.jupiter.api.Test;

      class HoldsTest {
        @Test
        void addingZeroKeepsIt() {
          forAll(integers()).check(number -> assertTrue(number + 0 == number));
        }

        @Test
        void smallNumbersOnly() {
          forAll(integers()).check(number -> assertTrue(number < 10, "small"));
        }
      }
      """;

  private static Path project(String name) throws IOException {
    return ProptasticPluginTest.project(name, "", Map.of("HoldsTest.java", HOLDS));
  }

  @Test
  void bareItListsThePropertiesAndACardSaysTheFailureInThePluginsWords() throws IOException {
    var project = project("explain");
    ProptasticPluginTest.gradle(project, "proptasticRun", "-Pproptastic.seed=0x5eed")
        .buildAndFail();
    var listed = ProptasticPluginTest.gradle(project, "proptasticExplain").build();
    assertThat(listed.task(":test").getOutcome()).isEqualTo(TaskOutcome.SKIPPED);
    assertThat(listed.getOutput())
        .contains(" ✓ HoldsTest#addingZeroKeepsIt  passed 100 tries · HoldsTest.java:")
        .contains(" ✗ HoldsTest#smallNumbersOnly   failed · counterexample c")
        .contains(
            " Next: gradle proptasticExplain -Pproptastic.property='HoldsTest#addingZeroKeepsIt'");
    var card =
        ProptasticPluginTest.gradle(
                project, "proptasticExplain", "-Pproptastic.property=smallNumbersOnly")
            .build()
            .getOutput();
    assertThat(card)
        .contains("  ✗ FAILED  HoldsTest#smallNumbersOnly")
        .contains("    ┌─ src/test/java/HoldsTest.java:")
        .contains("      check said: small ==> expected: <true> but was: <false>")
        .contains("rerun: gradle proptasticRun -Pproptastic.only='HoldsTest#smallNumbersOnly()'")
        .contains(" Next: gradle proptasticExample -Pproptastic.id=c")
        .contains("  runs under: test, in the build's root");
    var pass =
        ProptasticPluginTest.gradle(
                project, "proptasticExplain", "-Pproptastic.property=addingZeroKeepsIt")
            .build()
            .getOutput();
    assertThat(pass)
        .contains("    how sure: 0 of 100 tries failed")
        .contains("    the bound: if 2.95% of inputs drawn this way failed")
        .contains(" Next: gradle proptasticRun -Pproptastic.only='HoldsTest#addingZeroKeepsIt'");
  }

  @Test
  void aPropertyWithNoLastRunRunsOnceThroughItsTestTask() throws IOException {
    var project = project("explain-unrun");
    ProptasticPluginTest.gradle(project, "proptasticRun", "-Pproptastic.seed=0x5eed")
        .buildAndFail();
    try (var events = Files.list(project.resolve("build/proptastic/events"))) {
      for (var event : events.filter(file -> file.toString().contains("addingZero")).toList()) {
        Files.delete(event);
      }
    }
    var result =
        ProptasticPluginTest.gradle(
                project, "proptasticExplain", "-Pproptastic.property=addingZeroKeepsIt")
            .build();
    assertThat(result.task(":test").getOutcome()).isEqualTo(TaskOutcome.SUCCESS);
    assertThat(result.getOutput())
        .contains(
            "proptastic: there's no last run of HoldsTest#addingZeroKeepsIt, so it runs once:"
                + " gradle proptasticRun -Pproptastic.only='HoldsTest#addingZeroKeepsIt()'")
        .contains("  ✓ PASSED  HoldsTest#addingZeroKeepsIt");
  }

  @Test
  void anOutcomeItDoesntKnowFailsTheBuildWithTheLineAgain() throws IOException {
    var project = project("explain-outcome");
    ProptasticPluginTest.gradle(project, "proptasticRun", "-Pproptastic.seed=0x5eed")
        .buildAndFail();
    var failed =
        ProptasticPluginTest.gradle(
                project,
                "proptasticExplain",
                "-Pproptastic.property=addingZeroKeepsIt",
                "-Pproptastic.outcome=leap")
            .buildAndFail();
    assertThat(failed.getOutput())
        .contains("HoldsTest#addingZeroKeepsIt follows no model, so it has no outcomes.")
        .contains("  gradle proptasticExplain -Pproptastic.property='HoldsTest#addingZeroKeepsIt'");
  }
}
