package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@code corpus} on what a real run of a Gradle build left, proptastic-rs's {@code
 * tests/fixtures/calendar}, with a corpus written here as the library writes one. What it prints is
 * held to proptastic-rs's {@code docs/corpus.md}, as its {@code tests/corpus.rs} holds the CLI. The
 * build that re-keys is a stand-in, as the CLI's test's wrapper is: it stamps the entries whose
 * choices it's told decode with today's fingerprint.
 */
class CorpusTest {
  private static final String NOVEMBER = "calendar.CalendarTest#novemberHas30Days()";
  private static final String LEAP = "calendar.CalendarTest#followsTheLeapYearRule()";
  private static final String RAN =
      "./gradlew test --rerun --tests calendar.CalendarTest.novemberHas30Days";

  @TempDir Path dir;

  /** What the stand-in re-keying build did: the properties it ran, and what it said first. */
  private static final class Rekeyed {
    List<Module.Known> ran = List.of();
    String said = "";
  }

  /**
   * {@code corpus} with {@code args}, the CLI's words, in {@code environment}: a prune's stale
   * properties re-keyed first, the entries whose choices are {@code decodes} stamped as today's.
   */
  private static Run.Answer corpus(
      Path project, Map<String, String> environment, Rekeyed rekeyed, String... args) {
    var given = new LinkedHashMap<String, List<String>>();
    var line = new java.util.ArrayList<>(List.of("corpus"));
    for (var arg : args) {
      var named = arg.substring(2).split("=", 2);
      given.put(named[0], List.of(named.length > 1 ? named[1] : ""));
      line.add(arg);
    }
    var options = Options.of(given);
    var corpus =
        new Corpus(options, line, new Run.Said("full", false, Spelling.CLI), environment, project);
    var plan = corpus.plan(ExplainTest.modules(project));
    if (options.flag("prune") && !plan.stale().isEmpty()) {
      rekeyed.ran = plan.stale();
      rekeyed.said = Corpus.rekeying(RAN);
      var decodes = environment.getOrDefault("FAKE_DECODES", "");
      if (!decodes.isEmpty()) {
        stamp(project, decodes);
      }
    }
    return corpus.answer(plan, project);
  }

  private static Run.Answer corpus(Path project, String... args) {
    return corpus(project, Map.of(), new Rekeyed(), args);
  }

  /** The entries whose choices are {@code decodes}, stamped with today's fingerprint. */
  private static void stamp(Path project, String decodes) {
    try (Stream<Path> files = Files.walk(project.resolve(CorpusFiles.DIR))) {
      for (var entry : files.filter(file -> file.toString().endsWith(".txt")).toList()) {
        var text = Files.readString(entry);
        if (text.lines().anyMatch(each -> each.equals("choices=" + decodes))) {
          Files.writeString(entry, text.replaceAll("(?m)^domain=.*$", "domain=" + today()));
        }
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** An entry with {@code choices}, found under domains {@code domain}, kept for {@code key}. */
  private static String kept(Path root, String key, String choices, String domain) {
    var read = Choices.parse(choices);
    var keptDir = CorpusFiles.dir(root, key);
    var name = CorpusFiles.hash(read);
    try {
      Files.createDirectories(keptDir);
      Files.writeString(
          keptDir.resolve(CorpusFiles.DESCRIPTION),
          "key=" + key + "\ndomain=" + domain + "\nshape=integers[1,3000]\n");
      Files.writeString(
          keptDir.resolve(name + ".txt"),
          "proptastic.corpus/v1\nchoices="
              + read.text()
              + "\ndomain="
              + domain
              + "\ninput=year = "
              + (read.values().get(0) + 1)
              + "\n");
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return name;
  }

  private static String today() {
    return CorpusFiles.fingerprint("integers[1,3000]");
  }

  /** The calendar's corpus: November's inputs, two stale; and two orphans. */
  private static void keptAsRun(Path project) {
    var root = project.resolve(CorpusFiles.DIR);
    for (var year : List.of("10/2999", "232/2999", "1999/2999")) {
      kept(root, NOVEMBER, year, today());
    }
    for (var year : List.of("3/2999", "40/99")) {
      kept(root, NOVEMBER, year, "0123456789abcdef");
    }
    kept(root, "calendar.CalendarTest#novemberHasThirtyDays()", "5/2999", today());
    kept(root, "id.leap-years", "399/2999", today());
  }

  private static List<String> names(Path project, String key) throws IOException {
    var keptDir = CorpusFiles.dir(project.resolve(CorpusFiles.DIR), key);
    if (!Files.isDirectory(keptDir)) {
      return List.of();
    }
    try (Stream<Path> files = Files.list(keptDir)) {
      return files
          .map(file -> file.getFileName().toString())
          .filter(name -> !name.equals(CorpusFiles.DESCRIPTION))
          .sorted()
          .toList();
    }
  }

  private static String documented(String name) {
    return ExplainTest.documented("corpus.md", name);
  }

  @Test
  void itShowsEachPropertysInputsTheStaleAndTheOrphansWithTheirCause() throws IOException {
    var project = ExplainTest.project(dir);
    keptAsRun(project);
    assertThat(corpus(project).stdout()).isEqualTo(documented("list"));
    var only = corpus(project, "--only=followsTheLeapYearRule").stdout();
    assertThat(only)
        .contains("CalendarTest#followsTheLeapYearRule  none")
        .doesNotContain("novemberHas30Days");
    delete(CorpusFiles.dir(project.resolve(CorpusFiles.DIR), "id.leap-years"));
    assertThat(corpus(project).stdout()).contains(" ! 1 orphan: renamed tests? give them .id(…)\n");
  }

  @Test
  void mergeCopiesInWhatIsntKeptByName() throws IOException {
    var project = ExplainTest.project(dir);
    keptAsRun(project);
    var ci = project.resolve("ci-corpus");
    kept(ci, NOVEMBER, "10/2999", today());
    kept(ci, NOVEMBER, "1234/2999", today());
    kept(ci, LEAP, "3/2999", today());
    kept(ci, "calendar.Elsewhere#holds()", "1/2999", today());
    assertThat(corpus(project, "--merge=ci-corpus").stdout()).isEqualTo(documented("merge"));
    assertThat(names(project, NOVEMBER)).hasSize(6);
    assertThat(names(project, LEAP)).hasSize(1);
    assertThat(names(project, "calendar.Elsewhere#holds()")).hasSize(1);
    assertThat(corpus(project, "--merge=ci-corpus").stdout())
        .startsWith("merged 0 new inputs from ci-corpus into 0 properties' corpora");
    assertThatThrownBy(() -> corpus(project, "--merge=nowhere"))
        .isInstanceOfSatisfying(
            Failure.class,
            failure -> {
              assertThat(failure.code().exit()).isEqualTo(2);
              assertThat(failure.rendered())
                  .startsWith("proptastic: --merge=nowhere names no directory");
            });
  }

  @Test
  void aPropertyLeftOutIsNeitherShownNorMerged() throws IOException {
    var project = ExplainTest.project(dir);
    keptAsRun(project);
    assertThat(corpus(project, "--skip=november*").stdout())
        .contains("followsTheLeapYearRule")
        .doesNotContain("novemberHas30Days");
    var ci = project.resolve("ci-corpus");
    kept(ci, NOVEMBER, "1234/2999", today());
    kept(ci, LEAP, "3/2999", today());
    kept(ci, "calendar.Elsewhere#holds()", "1/2999", today());
    var before = names(project, NOVEMBER);
    assertThat(corpus(project, "--merge=ci-corpus", "--skip=november*").stdout())
        .startsWith("merged 2 new inputs from ci-corpus");
    assertThat(names(project, NOVEMBER)).isEqualTo(before);
    assertThat(names(project, LEAP)).hasSize(1);
  }

  @Test
  void aCorpusSharedWithAPropertyLeftOutIsMerged() throws IOException {
    var project = ExplainTest.project(dir);
    var manifest = project.resolve("build/proptastic/properties.json");
    Files.writeString(
        manifest,
        Files.readString(manifest)
            .replace("\"key\":\"" + NOVEMBER + "\"", "\"key\":\"" + LEAP + "\""));
    kept(project.resolve("ci-corpus"), LEAP, "3/2999", today());
    assertThat(corpus(project, "--merge=ci-corpus", "--only=novemberHas30Days").stdout())
        .startsWith("merged 1 new input");
  }

  @Test
  void pruneDropsOrphansRekeysWhatDecodesAndKeepsTheCover() throws IOException {
    var project = ExplainTest.project(dir);
    keptAsRun(project);
    var root = project.resolve(CorpusFiles.DIR);
    var small = kept(root, NOVEMBER, "0/2999", today());
    var ten = CorpusFiles.hash(Choices.parse("10/2999"));
    var big = CorpusFiles.hash(Choices.parse("1999/2999"));
    Files.writeString(
        project.resolve("matrix.tsv"),
        String.join(
            "",
            NOVEMBER + "\t" + small + "\tm1\tcaught\tfresh\n",
            NOVEMBER + "\t" + small + "\tm2\tpassed\tfresh\n",
            NOVEMBER + "\t" + ten + "\tm1\tcaught\tfresh\n",
            NOVEMBER + "\t" + ten + "\tm2\tcaught\tfresh\n",
            NOVEMBER + "\t" + big + "\tm2\tcaught\tfresh\n",
            "short line\n"));
    var environment = new HashMap<String, String>();
    environment.put("PROPTASTIC_CORPUS_MATRIX", "matrix.tsv");
    environment.put("FAKE_DECODES", "3/2999");
    var rekeyed = new Rekeyed();
    var pruned = corpus(project, environment, rekeyed, "--prune");
    assertThat(pruned.stdout()).isEqualTo(documented("prune"));
    assertThat(rekeyed.said)
        .isEqualTo(
            "proptastic: running the properties with stale inputs, to keep those that still"
                + " decode: "
                + RAN
                + "\n");
    assertThat(rekeyed.ran).extracting(each -> each.property().id()).containsExactly(NOVEMBER);
    var left = names(project, NOVEMBER);
    assertThat(left).hasSize(3).contains(ten + ".txt").doesNotContain(small + ".txt");
    assertThat(root.resolve("id.leap-years")).doesNotExist();
    var again = corpus(project, "--prune").stdout();
    assertThat(again)
        .contains("no entry was stale")
        .contains("no minimal cover: it needs a mutastic run");
    assertThatThrownBy(() ->
            corpus(
                project, Map.of("PROPTASTIC_CORPUS_MATRIX", "gone.tsv"), new Rekeyed(), "--prune"))
        .isInstanceOfSatisfying(
            Failure.class, failure -> assertThat(failure.code().exit()).isEqualTo(2))
        .hasMessageContaining("couldn't read PROPTASTIC_CORPUS_MATRIX, gone.tsv");
  }

  @Test
  void pruneHoldsEachPropertyToItsCap() throws IOException {
    var project = ExplainTest.project(dir);
    var root = project.resolve(CorpusFiles.DIR);
    for (int year = 0; year < 20; year++) {
      kept(root, LEAP, year + "/2999", today());
    }
    assertThat(corpus(project, "--prune").stdout())
        .contains("each property holds at most 16; 4 past it dropped");
    var left = names(project, LEAP);
    assertThat(left)
        .hasSize(16)
        .contains(CorpusFiles.hash(Choices.parse("0/2999")) + ".txt")
        .doesNotContain(CorpusFiles.hash(Choices.parse("19/2999")) + ".txt");
  }

  @Test
  void aCorpusTurnedOffOrAProjectNeverRunSaysSo() throws IOException {
    var project = ExplainTest.project(dir);
    var off = corpus(project, Map.of("PROPTASTIC_CORPUS", "off"), new Rekeyed());
    assertThat(off.exit()).isZero();
    assertThat(off.stdout()).startsWith("the corpus is off here");
    delete(project.resolve("build/proptastic"));
    var never = corpus(project).stdout();
    assertThat(never)
        .startsWith("proptastic knows no property here yet")
        .endsWith("the corpus is a cache; a fuzz run rebuilds it\n");
  }

  @Test
  void aCorpusElsewhereIsReadWhereItIs() {
    var project = ExplainTest.project(dir);
    kept(project.resolve("kept"), NOVEMBER, "10/2999", today());
    var listed = corpus(project, Map.of("PROPTASTIC_CORPUS", "kept"), new Rekeyed()).stdout();
    assertThat(listed)
        .contains("CalendarTest#novemberHas30Days           1 input")
        .contains("  Corpus  kept\n");
  }

  @Test
  void aPluginWritesEachCommandItOffersItsOwnWay() {
    var project = ExplainTest.project(dir);
    keptAsRun(project);
    var gradle = new Spelling("./gradlew proptastic", Spelling.Style.TASK, "");
    var corpus =
        new Corpus(
            Options.of(Map.of()),
            List.of("corpus"),
            new Run.Said("concise", false, gradle),
            Map.of(),
            project);
    assertThat(corpus.answer(corpus.plan(ExplainTest.modules(project)), project).stdout())
        .contains("  ./gradlew proptasticCorpus -Pproptastic.prune drops them; nothing does it");
  }

  private static void delete(Path dir) throws IOException {
    try (Stream<Path> files = Files.walk(dir)) {
      for (var file : files.sorted(java.util.Comparator.reverseOrder()).toList()) {
        Files.delete(file);
      }
    }
  }
}
