package io.proptastic.gradle;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Map;
import org.gradle.testkit.runner.TaskOutcome;
import org.junit.jupiter.api.Test;

/**
 * {@code proptasticCorpus} in real builds, through TestKit: the inputs a failing run kept, an
 * orphan said with its cause and pruned, and a prune of stale entries that runs their property
 * first, re-keying.
 */
class ProptasticCorpusTest {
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

  /** A failure's input goes into the corpus, as it does in the nightly profile. */
  private static final String RECORD = "proptastic {\n    corpusRecord = \"true\"\n}\n";

  @Test
  void itShowsWhatsKeptAndAPruneSaysWhatItDropped() throws IOException {
    var project = ProptasticPluginTest.project("corpus", RECORD, Map.of("SmallTest.java", SMALL));
    ProptasticPluginTest.gradle(project, "proptasticRun", "-Pproptastic.seed=0x5eed")
        .buildAndFail();
    var orphan = Files.createDirectories(project.resolve(".proptastic/corpus/id.gone"));
    Files.writeString(orphan.resolve("0123456789abcdef.txt"), "choices=0/1\ndomain=x\n");
    var shown = ProptasticPluginTest.gradle(project, "proptasticCorpus").build();
    assertThat(shown.task(":test").getOutcome()).isEqualTo(TaskOutcome.SKIPPED);
    assertThat(shown.getOutput())
        .contains(" Inputs kept ───")
        .contains("  SmallTest#smallNumbersOnly  1 input\n")
        .contains(" ! 1 orphan: an .id(…) changed, or its property is gone")
        .contains(
            "  gradle proptasticCorpus -Pproptastic.prune drops them; nothing does it unasked.")
        .contains("  Corpus  .proptastic/corpus")
        .contains("the corpus is a cache; a fuzz run rebuilds it");
    var pruned =
        ProptasticPluginTest.gradle(project, "proptasticCorpus", "-Pproptastic.prune").build();
    assertThat(pruned.task(":test").getOutcome()).isEqualTo(TaskOutcome.SKIPPED);
    assertThat(pruned.getOutput())
        .contains("dropped 1 orphan: id.gone.")
        .contains("no entry was stale.")
        .contains("no minimal cover: it needs a mutastic run")
        .contains("the corpus is a cache; a fuzz run rebuilds it. A prune has no undo.");
    assertThat(orphan).doesNotExist();
  }

  @Test
  void aPruneOfStaleEntriesRunsTheirPropertyFirstToRekeyThem() throws IOException {
    var project =
        ProptasticPluginTest.project("corpus-stale", RECORD, Map.of("SmallTest.java", SMALL));
    ProptasticPluginTest.gradle(project, "proptasticRun", "-Pproptastic.seed=0x5eed")
        .buildAndFail();
    // found under other domains than the property's now, as after a change of its forAll
    try (var entries = Files.walk(project.resolve(".proptastic/corpus"))) {
      for (var entry : entries.filter(file -> file.toString().endsWith(".txt")).toList()) {
        if (!entry.getFileName().toString().equals("property.txt")) {
          Files.writeString(
              entry,
              Files.readString(entry).replaceAll("(?m)^domain=.*$", "domain=0123456789abcdef"));
        }
      }
    }
    assertThat(ProptasticPluginTest.gradle(project, "proptasticCorpus").build().getOutput())
        .contains("stale");
    var pruned =
        ProptasticPluginTest.gradle(project, "proptasticCorpus", "-Pproptastic.prune").build();
    assertThat(pruned.task(":test").getOutcome()).isEqualTo(TaskOutcome.SUCCESS);
    assertThat(pruned.getOutput())
        .contains(
            "proptastic: running the properties with stale inputs, to keep those that still"
                + " decode: gradle proptasticRun -Pproptastic.only='SmallTest#smallNumbersOnly()'")
        .contains(
            "of the stale entries, 1 still decodes and was re-keyed; 0 didn't, and were dropped.");
    assertThat(ProptasticPluginTest.gradle(project, "proptasticCorpus").build().getOutput())
        .doesNotContain("stale");
  }
}
