package io.proptastic.gradle;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * {@code proptasticFuzz} in real builds, through TestKit: proptastic's own header reader, which
 * divides by a count of blocks only the magic bytes {@code CA FE BA BE} reach. On the test JDK 25
 * the plugin's own worker finds them, coverage-guided; on 17 the test task runs a round.
 */
class ProptasticFuzzTest {
  private static final String READER =
      """
      package codec;

      import java.util.Optional;

      public final class HeaderReader {
        private static final int[] MAGIC = {0xCA, 0xFE, 0xBA, 0xBE};

        private HeaderReader() {}

        public static Optional<Integer> read(byte[] bytes) {
          if (bytes.length < 6) {
            return Optional.empty();
          }
          for (int at = 0; at < MAGIC.length; at++) {
            if (Byte.toUnsignedInt(bytes[at]) != MAGIC[at]) {
              return Optional.empty();
            }
          }
          return Optional.of(Byte.toUnsignedInt(bytes[5]) / Byte.toUnsignedInt(bytes[4]));
        }
      }
      """;

  private static final String TEST =
      """
      package codec;

      import static io.proptastic.Proptastic.bytes;
      import static io.proptastic.Proptastic.forAll;
      import static io.proptastic.bounds.Bounds.atLeast;
      import static io.proptastic.bounds.Bounds.atMost;
      import static org.junit.jupiter.api.Assertions.assertTrue;

      import org.junit.jupiter.api.Test;

      class HeaderTest {
        @Test
        void anyBytesReadAsAHeaderOrNone() {
          forAll(bytes().ofSize(atLeast(6), atMost(12))).check(HeaderReader::read);
        }

        @Test
        void aShortHeaderIsNone() {
          forAll(bytes().ofSize(atMost(5)))
              .check(bytes -> assertTrue(HeaderReader.read(bytes).isEmpty()));
        }
      }
      """;

  private static Path project(String name, String extra) throws IOException {
    var sources = Map.of("codec/HeaderReader.java", READER, "codec/HeaderTest.java", TEST);
    var project = ProptasticPluginTest.project(name, extra, sources);
    // registers the properties: the reader's division by zero is too rare for a run to find
    ProptasticPluginTest.gradle(project, "proptasticRun", "-Pproptastic.seed=0x5eed").build();
    return project;
  }

  /** A project whose tests run on JDK 25, where the worker can search. */
  private static Path guided(String name) throws IOException {
    var home = System.getProperty("jdk25.home").replace("\\", "/");
    var project =
        project(
            name,
            """
            tasks.test {
                javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
            }
            """);
    Files.writeString(
        project.resolve("gradle.properties"),
        "org.gradle.java.installations.paths="
            + home
            + "\norg.gradle.java.installations.auto-download=false\n");
    return project;
  }

  /** The inputs in the project's corpus. */
  private static List<Path> corpus(Path project) throws IOException {
    var corpus = project.resolve(".proptastic/corpus");
    if (!Files.exists(corpus)) {
      return List.of();
    }
    try (Stream<Path> files = Files.walk(corpus)) {
      return files
          .filter(Files::isRegularFile)
          .filter(file -> !file.endsWith("property.txt"))
          .toList();
    }
  }

  /** Two nights on fresh machines, which keep the corpus alone, then the fix. */
  @Test
  void aNightsFindIsInTheCorpusTheNextNightSearchesTheRestAndAFixSearchesAll() throws IOException {
    var project = guided("nights");
    var search = new String[] {"proptasticFuzz", "-Pproptastic.for=8s"};
    var unrecorded =
        ProptasticPluginTest.gradle(
                project, search[0], search[1], "-Pproptastic.corpusRecord=false")
            .buildAndFail();
    assertThat(unrecorded.getOutput()).contains("the search found a counterexample");
    assertThat(corpus(project)).isEmpty();
    ProptasticPluginTest.gradle(project, "clean").build();
    ProptasticPluginTest.gradle(project, "proptasticRun").build();
    var first = ProptasticPluginTest.gradle(project, search).buildAndFail();
    assertThat(first.getOutput()).contains("the search found a counterexample");
    assertThat(corpus(project)).hasSize(1);
    ProptasticPluginTest.gradle(project, "clean").build();
    // the night's run fails on the find, and registers every property all the same
    ProptasticPluginTest.gradle(project, "proptasticRun").buildAndFail();
    delete(project.resolve("build/proptastic/counterexamples"));
    var second =
        ProptasticPluginTest.gradle(project, search[0], "-Pproptastic.for=4s").buildAndFail();
    assertThat(second.getOutput())
        .contains(" ! HeaderTest#anyBytesReadAsAHeaderOrNone already fails, so fuzz didn't search")
        .containsPattern(" · nothing new found · 1 property already failing")
        .contains("the search found nothing new, but a property already fails or an input hung");
    var reader = project.resolve("src/test/java/codec/HeaderReader.java");
    var broken = Files.readString(reader);
    Files.writeString(
        reader, broken.replace("(bytes[4]))", "(bytes[4] == 0 ? (byte) 1 : bytes[4]))"));
    assertThat(Files.readString(reader)).isNotEqualTo(broken);
    var fixed = ProptasticPluginTest.gradle(project, search[0], "-Pproptastic.for=4s").build();
    assertThat(fixed.getOutput()).contains(" · nothing found");
    assertThat(corpus(project)).hasSize(1);
  }

  private static void delete(Path root) throws IOException {
    try (Stream<Path> files = Files.walk(root)) {
      for (var file : files.sorted(Comparator.reverseOrder()).toList()) {
        Files.delete(file);
      }
    }
  }

  @Test
  void onJdk25TheWorkerFindsTheMagicBytesCoverageGuided() throws IOException {
    var project = guided("guided");
    var found =
        ProptasticPluginTest.gradle(
                project,
                "proptasticFuzz",
                "-Pproptastic.for=60s",
                "-Pproptastic.seed=0x5eed",
                "-Pproptastic.only=anyBytesReadAsAHeaderOrNone")
            .buildAndFail();
    var output = found.getOutput();
    assertThat(output)
        .contains("fuzz: coverage-guided, counting branches in codec/: 1 worker, proptastic-fuzz ")
        .contains(" on JDK 25 · seed 0x5eed")
        .contains(" Found ───")
        .contains("✗ HeaderTest#anyBytesReadAsAHeaderOrNone  counterexample ")
        .contains(" Next: gradle proptasticExample -Pproptastic.id=")
        .contains("rerun: gradle proptasticRun -Pproptastic.only=")
        .contains(
            " · search again: gradle proptasticFuzz -Pproptastic.seed=0x5eed -Pproptastic.for=60s"
                + " -Pproptastic.only=anyBytesReadAsAHeaderOrNone")
        .contains("· seed 0x5eed · found ")
        .contains("the search found a counterexample");
    assertThat(found.task(":test").getOutcome())
        .isEqualTo(org.gradle.testkit.runner.TaskOutcome.SKIPPED);
    assertThat(project.resolve("build/proptastic/report/report.json")).exists();
  }

  @Test
  void onJdk17TheTestTaskRunsARoundAndSaysWhyItIsntGuided() throws IOException {
    var project = project("rounds", "");
    var rounds =
        ProptasticPluginTest.gradle(
                project,
                "proptasticFuzz",
                "-Pproptastic.for=2s",
                "-Pproptastic.only=*Header*",
                "-Pproptastic.skip=any*")
            .build();
    assertThat(rounds.getOutput())
        .contains("fuzz: searching 1 of 2 properties, for 2s")
        .contains(
            "fuzz: host rounds, not coverage-guided: the test JDK is 17, and the agent needs 24")
        .contains(" ! host rounds, not coverage-guided: the test JDK is 17, and the agent needs 24")
        .containsPattern("searched [0-9.]+s · [0-9.,M]+ tries · seed 0x[0-9a-f]+ · nothing found");
    var report = Files.readString(project.resolve("build/proptastic/report/report.json"));
    assertThat(report).contains("\"command\": \"fuzz\"").contains("\"guided\": false");
  }

  @Test
  void beforeAnyRunThereIsNothingToSearch() throws IOException {
    var sources = Map.of("codec/HeaderReader.java", READER, "codec/HeaderTest.java", TEST);
    var project = ProptasticPluginTest.project("unregistered", "", sources);
    var failed = ProptasticPluginTest.gradle(project, "proptasticFuzz").buildAndFail();
    assertThat(failed.getOutput())
        .contains("fuzz searches the properties a run has registered, and none has here yet.")
        .contains("  gradle proptasticRun");
  }
}
