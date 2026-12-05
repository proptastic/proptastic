package io.proptastic.gradle;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Map;
import org.gradle.testkit.runner.GradleRunner;
import org.gradle.testkit.runner.TaskOutcome;
import org.junit.jupiter.api.Test;

/**
 * The model tasks in real builds, through TestKit: a TLA+ spec's graph written, checked and
 * followed, with TLC set on the tests; and {@code lake build} for a Lake project, or a line saying
 * how to install Lean.
 */
class ProptasticModelsTest {
  private static final String SPEC =
      """
      ---- MODULE Counter ----
      EXTENDS Naturals
      CONSTANT Max
      VARIABLE i
      Init == i = 0
      Increment == i < Max /\\ i' = i + 1
      Reset == i > 0 /\\ i' = 0
      Next == Increment \\/ Reset
      ====
      """;

  private static final String FOLLOWS =
      """
      import static io.proptastic.Proptastic.*;
      import static org.junit.jupiter.api.Assertions.assertTrue;

      import java.util.Map;
      import org.junit.jupiter.api.Test;

      class CounterTest {
        static final class Counter {
          long count;
        }

        @Test
        void theCounterFollowsItsSpec() {
          var steps =
              steps(Counter::new)
                  .step("increment", counter -> { counter.count++; })
                  .step("reset", counter -> { counter.count = 0; });
          forAll(steps)
              .follows(spec("Counter", counter -> Map.of("i", counter.count), counter -> counter.count <= 3));
        }

        @Test
        void theTestsHaveTlc() {
          assertTrue(System.getenv("PROPTASTIC_TLC").endsWith("tla2tools-1.7.4.jar"));
        }
      }
      """;

  /** A build whose tests follow {@code models/tla/Counter.tla}. */
  private static Path counter(String name) throws IOException {
    var project = ProptasticPluginTest.project(name, "", Map.of("CounterTest.java", FOLLOWS));
    var tla = Files.createDirectories(project.resolve("models/tla"));
    Files.writeString(tla.resolve("Counter.tla"), SPEC);
    Files.writeString(tla.resolve("Counter.cfg"), "CONSTANT Max = 3\nINIT Init\nNEXT Next\n");
    return project;
  }

  @Test
  void aSpecsGraphIsWrittenThenCheckedAndTheTestsFollowItWithTlc() throws IOException {
    var project = counter("tlc");
    var unwritten = ProptasticPluginTest.gradle(project, "proptasticTlcCheck").buildAndFail();
    assertThat(unwritten.task(":proptasticTlcFetch").getOutcome()).isEqualTo(TaskOutcome.SUCCESS);
    assertThat(unwritten.getOutput())
        .contains(
            "proptastic: models/tla/Counter.dot isn't the graph TLC dumps from the spec:"
                + " gradle proptasticTlc writes it again, to commit");
    var written = ProptasticPluginTest.gradle(project, "proptasticTlc").build();
    assertThat(written.getOutput()).contains("proptastic: wrote models/tla/Counter.dot");
    assertThat(Files.readString(project.resolve("models/tla/Counter.dot"))).contains("Increment");
    var checked = ProptasticPluginTest.gradle(project, "check").build();
    assertThat(checked.task(":proptasticTlcCheck").getOutcome()).isEqualTo(TaskOutcome.SUCCESS);
    assertThat(checked.task(":test").getOutcome()).isEqualTo(TaskOutcome.SUCCESS);
    Files.writeString(
        project.resolve("models/tla/Counter.cfg"), "CONSTANT Max = 4\nINIT Init\nNEXT Next\n");
    var drifted = ProptasticPluginTest.gradle(project, "proptasticTlcCheck").buildAndFail();
    assertThat(drifted.getOutput()).contains("models/tla/Counter.dot isn't the graph TLC dumps");
    Files.writeString(
        project.resolve("models/tla/Counter.cfg"), "CONSTANT Max = 100000\nINIT Init\nNEXT Next\n");
    var past = ProptasticPluginTest.gradle(project, "proptasticTlc").build();
    assertThat(past.getOutput())
        .contains("proptastic: deleted models/tla/Counter.dot")
        .contains(
            "proptastic: models/tla/Counter.tla has more than 10,000 states, too many for a graph"
                + " worth committing, so none is written: a test follows it by TLC traces");
    assertThat(project.resolve("models/tla/Counter.dot")).doesNotExist();
    var traced = ProptasticPluginTest.gradle(project, "check").build();
    assertThat(traced.task(":proptasticTlcCheck").getOutcome()).isEqualTo(TaskOutcome.SUCCESS);
    assertThat(traced.task(":test").getOutcome()).isEqualTo(TaskOutcome.SUCCESS);
  }

  @Test
  void aProjectWithNoModelsFetchesNothingAndBuildsNothing() throws IOException {
    var project =
        ProptasticPluginTest.project(
            "no-models",
            "",
            Map.of(
                "PlainTest.java",
                """
                import static io.proptastic.Proptastic.*;
                import static org.junit.jupiter.api.Assertions.assertNull;

                import org.junit.jupiter.api.Test;

                class PlainTest {
                  @Test
                  void noTlc() {
                    assertNull(System.getenv("PROPTASTIC_TLC"));
                  }
                }
                """));
    var built = ProptasticPluginTest.gradle(project, "check").build();
    assertThat(built.task(":proptasticTlcFetch")).isNull();
    assertThat(built.task(":proptasticTlcDump").getOutcome()).isEqualTo(TaskOutcome.SKIPPED);
    assertThat(built.task(":proptasticLakeBuild").getOutcome()).isEqualTo(TaskOutcome.SKIPPED);
    assertThat(built.task(":test").getOutcome()).isEqualTo(TaskOutcome.SUCCESS);
  }

  /** A build with a Lake project in {@code models/lean}, run with {@code bin} as its PATH. */
  private static GradleRunner lean(Path project, Path bin) {
    var environment = new java.util.HashMap<>(System.getenv());
    environment.put("PATH", bin + ":/usr/bin:/bin");
    environment.put("ELAN_HOME", project.resolve("no-elan").toString());
    return ProptasticPluginTest.gradle(project, "test").withEnvironment(environment);
  }

  private static Path leanProject(String name) throws IOException {
    var project = ProptasticPluginTest.project(name, "", Map.of());
    var lean = Files.createDirectories(project.resolve("models/lean"));
    Files.writeString(lean.resolve("lakefile.toml"), "name = \"counter\"\n");
    Files.writeString(lean.resolve("Counter.lean"), "def run (n : Nat) : Nat := n\n");
    return project;
  }

  @Test
  void withoutLeanTheBuildSaysHowToInstallItAndGoesOn() throws IOException {
    var project = leanProject("no-lean");
    var bin = Files.createDirectories(project.resolve("bin"));
    var built = lean(project, bin).build();
    assertThat(built.task(":proptasticLakeBuild").getOutcome()).isEqualTo(TaskOutcome.SUCCESS);
    assertThat(built.getOutput())
        .contains("proptastic: Lean's lake isn't installed, so the Lean models in ")
        .contains("install elan (https://lean-lang.org/install)")
        .contains("A property that follows one fails until it's built.");
  }

  @Test
  void lakeBuildsTheModelsOnceForEachChangeToTheSources() throws IOException {
    var project = leanProject("lake");
    var bin = Files.createDirectories(project.resolve("bin"));
    var lake = bin.resolve("lake");
    Files.writeString(
        lake,
        """
        #!/bin/sh
        mkdir -p .lake/build/bin && touch .lake/build/bin/counter
        echo "Build completed successfully."
        """);
    Files.setPosixFilePermissions(lake, PosixFilePermissions.fromString("rwxr-xr-x"));
    assertThat(lean(project, bin).build().getOutput()).contains("Build completed successfully.");
    assertThat(lean(project, bin).build().getOutput())
        .doesNotContain("Build completed successfully.");
    Files.writeString(
        project.resolve("models/lean/Counter.lean"), "def run (n : Nat) : Nat := n + 0\n");
    assertThat(lean(project, bin).build().getOutput()).contains("Build completed successfully.");
  }
}
