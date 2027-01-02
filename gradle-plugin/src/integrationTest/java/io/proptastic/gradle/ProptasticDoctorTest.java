package io.proptastic.gradle;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * {@code proptasticDoctor} in real builds, through TestKit: it runs no test, each command it offers
 * is the build's own, advice passes, and something broken fails the build.
 */
class ProptasticDoctorTest {
  private static final String SMALL =
      """
      import static io.proptastic.Proptastic.*;

      import org.junit.jupiter.api.Test;

      class SmallTest {
        @Test
        void addingZeroChangesNothing() {
          forAll(integers()).seed(7).check(number -> org.junit.jupiter.api.Assertions.assertEquals(number, number + 0));
        }
      }
      """;

  @Test
  void itReadsTheProjectAndRunsNoTest() throws IOException {
    var project = ProptasticPluginTest.project("doctor", "", Map.of("SmallTest.java", SMALL));
    var before = ProptasticPluginTest.gradle(project, "proptasticDoctor").build();
    assertThat(before.task(":test")).isNull();
    assertThat(before.task(":compileTestJava")).isNull();
    assertThat(before.getOutput())
        .contains(
            " ! There are properties in 1 test file, and no run of them on record here  no-run\n")
        .contains("     fix  gradle proptasticRun   if one has passed already, the page has the")
        .contains("   Waiting  5 checks need a run\n    Doctor  [PASS] 1 to improve · 5 fine\n");
    ProptasticPluginTest.gradle(project, "proptasticRun").build();
    var after = ProptasticPluginTest.gradle(project, "proptasticDoctor").build();
    assertThat(after.task(":test")).isNull();
    assertThat(after.getOutput())
        .contains(" ! 1 property tries the same inputs every run, as .seed(…) is in its code")
        .contains("     SmallTest#addingZeroChangesNothing\n")
        .contains("From  the run on ")
        .contains(", today\n    Doctor  [PASS] 1 to improve · 10 fine\n");
  }

  @Test
  void aSettingInTheBlockNoPropertyCanReadFailsTheBuild() throws IOException {
    var project =
        ProptasticPluginTest.project(
            "doctor-broken",
            "proptastic {\n    tries = \"1k\"\n}\n",
            Map.of("SmallTest.java", SMALL));
    var broken = ProptasticPluginTest.gradle(project, "proptasticDoctor").buildAndFail();
    assertThat(broken.getOutput())
        .contains(" ✗ PROPTASTIC_TRIES is 1k, which isn't a whole number, so every property fails")
        .contains("     fix  change tries in the proptastic block, such as 1000\n")
        .contains("[FAIL] 1 broken · 1 to improve")
        .contains("proptastic: something is broken, as doctor says");
  }

  @Test
  void aToolsFormatIsAskedForAsAnyCommandsIs() throws IOException {
    var project = ProptasticPluginTest.project("doctor-jsonl", "", Map.of("SmallTest.java", SMALL));
    var events =
        ProptasticPluginTest.gradle(project, "proptasticDoctor", "-Pproptastic.format=jsonl")
            .build();
    assertThat(events.getOutput())
        .contains("\"reason\":\"doctor-finding\"")
        .contains("\"command\":\"gradle proptasticRun\"")
        .contains("\"reason\":\"doctor-finished\"");
    assertThat(Files.exists(project.resolve(".proptastic"))).isFalse();
  }
}
