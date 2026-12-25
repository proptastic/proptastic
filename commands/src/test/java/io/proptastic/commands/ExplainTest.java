package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.networknt.schema.InputFormat;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@code explain} on what a real run of a Gradle build left, proptastic-rs's {@code
 * tests/fixtures/calendar}: a calendar whose leap-year rule follows a model, a property that
 * classifies, and one that fails. What it prints is held to proptastic-rs's {@code
 * docs/explain.md}, captured from the CLI on the same files, as its {@code tests/explain.rs} holds
 * the CLI.
 */
class ExplainTest {
  static final String FOLLOWS = "calendar.CalendarTest#followsTheLeapYearRule()";

  @TempDir Path dir;

  /** A Gradle build of its own, with what the calendar's run left in it. */
  static Path project(Path dir) {
    copy(Fixtures.dir("cli/calendar/files"), dir.resolve("build/proptastic"));
    copy(Fixtures.dir("cli/calendar/src"), dir.resolve("src"));
    try {
      return dir.toRealPath();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  static void copy(Path from, Path to) {
    try (Stream<Path> files = Files.walk(from)) {
      for (var file : files.toList()) {
        var target = to.resolve(from.relativize(file).toString());
        if (Files.isDirectory(file)) {
          Files.createDirectories(target);
        } else {
          Files.copy(file, target);
        }
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  static List<Module> modules(Path project) {
    return List.of(new Module(project, project.resolve("build/proptastic")));
  }

  /**
   * {@code explain} with {@code args}, the CLI's words, read as the CLI reads them: a word after
   * the command its property, then its outcome; an option by its name.
   */
  private static Run.Answer explain(Path project, String... args) {
    var line = new ArrayList<String>(List.of("explain"));
    line.addAll(List.of(args));
    var given = new LinkedHashMap<String, List<String>>();
    var words = new ArrayList<>(List.of("property", "outcome"));
    for (var arg : args) {
      if (arg.startsWith("--")) {
        var named = arg.substring(2).split("=", 2);
        given
            .computeIfAbsent(named[0], name -> new ArrayList<>())
            .add(named.length > 1 ? named[1] : "");
      } else {
        given.put(words.remove(0), List.of(arg));
      }
    }
    var options = Options.of(given);
    var format = options.value("format").orElse("full");
    boolean color = options.value("color").filter("always"::equals).isPresent();
    var explain = new Explain(options, line, new Run.Said(format, color, Spelling.CLI));
    return explain.answer(explain.plan(modules(project)), project);
  }

  /** Two entries kept for the property that follows the model, one stale; and a proposal. */
  static void keptAndProposed(Path project) throws IOException {
    var kept = CorpusFiles.dir(project.resolve(CorpusFiles.DIR), FOLLOWS);
    Files.createDirectories(kept);
    for (var entry :
        Map.of("3/2999", CorpusFiles.fingerprint("integers[1,3000]"), "0/99", "0123456789abcdef")
            .entrySet()) {
      var choices = Choices.parse(entry.getKey());
      Files.writeString(
          kept.resolve(CorpusFiles.hash(choices) + ".txt"),
          "proptastic.corpus/v1\nchoices="
              + choices.text()
              + "\ndomain="
              + entry.getValue()
              + "\ninput=year = 4\n");
    }
    Files.createDirectories(project.resolve(".proptastic"));
    Files.writeString(
        project.resolve(".proptastic/proposals.yaml"),
        """
        proposals:
          - id: c890c8808
            property: 'calendar.CalendarTest#novemberHas30Days()'
            at: 'calendar/CalendarTest.java:29'
            code: 'forAll(integers().atLeast(1).atMost(3_000))'
            pin: '.example(1)'
            counterexample: 'year = 1'
            found: run
            when: '2026-12-03T07:01:51.147Z'
            seed: '0x1cf4306b152e2fe5'
            reason: 'November has 30 days in every year'
        """);
  }

  static String documented(String page, String name) {
    return RunDocsTest.documented(Fixtures.dir("cli/" + page), name);
  }

  @Test
  void bareItListsEveryPropertyAndHowItsLastRunWent() {
    var listed = explain(project(dir));
    assertThat(listed.exit()).isZero();
    assertThat(listed.stdout()).isEqualTo(documented("explain.md", "list"));
  }

  @Test
  void aPassSaysHowSureItIsInFullAndWhatTheModelSaid() throws IOException {
    var project = project(dir);
    keptAndProposed(project);
    var card = explain(project, "followsTheLeapYearRule");
    assertThat(card.exit()).isZero();
    assertThat(card.stdout()).isEqualTo(documented("explain.md", "pass"));
    var colored = explain(project, "followsTheLeapYearRule", "--color=always").stdout();
    assertThat(colored).contains("\u001b[2mhow sure:\u001b[0m");
    assertThat(colored).contains("    \u001b[2mthe bound:\u001b[0m");
  }

  @Test
  void anOutcomeSaysWhereItSitsItsShareAndItsSmallestInput() {
    var project = project(dir);
    var card = explain(project, "followsTheLeapYearRule", "leap");
    assertThat(card.stdout()).isEqualTo(documented("explain.md", "outcome"));
    assertThatThrownBy(() -> explain(project, "followsTheLeapYearRule", "lep"))
        .isInstanceOfSatisfying(
            Failure.class,
            failure -> {
              assertThat(failure.code().exit()).isEqualTo(2);
              assertThat(failure.rendered())
                  .isEqualTo(
                      "proptastic: CalendarTest#followsTheLeapYearRule's model has no outcome lep."
                          + " There's one called leap.\n"
                          + "  proptastic explain followsTheLeapYearRule leap\n");
            });
    assertThatThrownBy(() -> explain(project, "followsTheLeapYearRule", "sometimes"))
        .hasMessageContaining("Its outcomes: leap and common.");
    assertThatThrownBy(() -> explain(project, "everyMonthHasAtLeast28Days", "leap"))
        .hasMessageContaining("follows no model, so it has no outcomes");
    assertThatThrownBy(() -> explain(project, "novemberHas30Days", "leap"))
        .hasMessageContaining("last run didn't pass");
  }

  @Test
  void aFailureSaysItsCounterexampleAndWhatToRunToKeepIt() throws IOException {
    var project = project(dir);
    keptAndProposed(project);
    var card = explain(project, "novemberHas30Days");
    assertThat(card.stdout()).isEqualTo(documented("explain.md", "failure"));
  }

  /**
   * The captured failure was its saved counterexample's, replayed before any try. A new one says
   * its tries.
   */
  @Test
  void aNewFailureSaysHowManyTriesFoundIt() throws IOException {
    var project = project(dir);
    var event =
        project.resolve(
            "build/proptastic/events/calendar.CalendarTest_novemberHas30Days__-873013e2.json");
    var replayed = Files.readString(event);
    assertThat(replayed).contains("\"tries\":0,");
    Files.writeString(event, replayed.replace("\"tries\":0,", "\"tries\":1234,"));
    assertThat(explain(project, "novemberHas30Days").stdout())
        .contains("c890c8808 · after 1,234 tries · seed 0x1cf4306b152e2fe5\n");
  }

  /** A last run that failed with no counterexample ran, and says what it said (decision 218). */
  @Test
  void aFailureWithNoCounterexampleSaysWhy() throws IOException {
    var project = project(dir);
    var ended = EventTest.text(Fixtures.dir("events/failed-a-health-check.json"));
    Files.writeString(
        project.resolve(
            "build/proptastic/events/"
                + "calendar.CalendarTest_everyMonthHasAtLeast28Days__-54d4a378.json"),
        ended);
    var card = explain(project, "everyMonthHasAtLeast28Days").stdout();
    assertThat(card)
        .contains("✗ FAILED")
        .contains("last run: failed with no counterexample · after 9 tries · seed 0x5eed\n")
        .contains("it said: evens failed a health check (seed 0x5eed)\n")
        .containsOnlyOnce("PROPTASTIC_SEED");
    assertThat(explain(project).stdout())
        .containsPattern("✗ CalendarTest#everyMonthHasAtLeast28Days +failed with no counterex");
  }

  /** One that gave up has no rerun line in its message, so it's a fact of its own. */
  @Test
  void aMessageWithNoRerunLineGetsOne() throws IOException {
    var project = project(dir);
    var ended = EventTest.text(Fixtures.dir("events/failed-a-health-check.json"));
    var gaveUp =
        ended.substring(0, ended.indexOf("\"rendered\":")) + "\"rendered\":\"evens gave up\"}";
    Files.writeString(
        project.resolve(
            "build/proptastic/events/"
                + "calendar.CalendarTest_everyMonthHasAtLeast28Days__-54d4a378.json"),
        gaveUp);
    assertThat(explain(project, "everyMonthHasAtLeast28Days").stdout())
        .contains("it said: evens gave up\n")
        .contains("rerun: PROPTASTIC_SEED=0x5eed ./gradlew test --tests 'SortTest.evens'\n");
  }

  @Test
  void aPropertyWithNoLastRunRunsOnceFirst() throws IOException {
    var project = project(dir);
    var name = "calendar.CalendarTest_everyMonthHasAtLeast28Days__-54d4a378.json";
    var event = project.resolve("build/proptastic/events/" + name);
    Files.delete(event);
    var options = Options.of(Map.of("property", List.of("everyMonthHasAtLeast28Days")));
    var line = List.of("explain", "everyMonthHasAtLeast28Days");
    var explain = new Explain(options, line, new Run.Said("full", false, Spelling.CLI));
    var plan = explain.plan(modules(project));
    assertThat(plan.unrun()).hasSize(1);
    var ran = "./gradlew test --rerun --tests calendar.CalendarTest.everyMonthHasAtLeast28Days";
    assertThat(Explain.runsOnce(plan.unrun().get(0), ran))
        .isEqualTo(
            "proptastic: there's no last run of CalendarTest#everyMonthHasAtLeast28Days, so it"
                + " runs once: "
                + ran
                + "\n");
    Files.copy(Fixtures.dir("cli/calendar/files/events/" + name), event);
    assertThat(explain.answer(plan, project).stdout()).contains("cases: february 16 (16%)");
    Files.delete(event);
    var still = explain.answer(plan, project).stdout();
    assertThat(still).contains("NOT RUN").contains("last run: none");
  }

  /** The corpus fact reads the corpus where {@code PROPTASTIC_CORPUS} puts it, as a run does. */
  @Test
  void theCorpusIsReadWhereTheEnvironmentPutsIt() throws IOException {
    var project = project(dir);
    keptAndProposed(project);
    Files.move(project.resolve(CorpusFiles.DIR), project.resolve("elsewhere"));
    var at = "src/test/java/calendar/CalendarTest.java:13";
    var options = Options.of(Map.of("at", List.of(at), "format", List.of("jsonl")));
    var line = List.of("explain", "--at=" + at, "--format=jsonl");
    var explain =
        new Explain(
            options,
            line,
            new Run.Said("jsonl", false, Spelling.CLI),
            Map.of("PROPTASTIC_CORPUS", "elsewhere"));
    var lines = explain.answer(explain.plan(modules(project)), project).stdout();
    var read = JsonMapper.builder().build().readTree(lines.stripTrailing());
    assertThat(read.at("/corpus/entries").asInt()).isEqualTo(2);
  }

  @Test
  void aToolReadsEachPropertyAsALineOfJson() throws IOException {
    var project = project(dir);
    keptAndProposed(project);
    var at = "--at=src/test/java/calendar/CalendarTest.java:13";
    var lines = explain(project, at, "--format=jsonl").stdout();
    var read = JsonMapper.builder().build().readTree(lines.stripTrailing());
    assertThat(read.get("schema").asString()).isEqualTo("proptastic.explain/v1");
    assertThat(read.get("id").asString()).isEqualTo(FOLLOWS);
    assertThat(read.get("replacedBy").isNull()).isTrue();
    assertThat(read.get("source").asString()).isEqualTo("src/test/java/calendar/CalendarTest.java");
    assertThat(read.at("/event/outcomes/0/smallest").asString()).isEqualTo("4");
    assertThat(read.at("/corpus/entries").asInt()).isEqualTo(2);
    assertThat(read.at("/corpus/stale").asInt()).isEqualTo(1);
    var all = explain(project, "--format=jsonl").stdout().lines().toList();
    assertThat(all).hasSize(3);
    JsonNode failing = JsonMapper.builder().build().readTree(all.get(2));
    assertThat(failing.at("/counterexample/id").asString()).isEqualTo("c890c8808");
    assertThat(failing.get("proposals").toString()).isEqualTo("[\"c890c8808\"]");
  }

  /**
   * What a run before {@code followsTheLeapYearRule} was renamed from {@code
   * leapYearsFollowTheRule}, at the same line, left: the old name's manifest line, and its pass,
   * started {@code started}.
   */
  private static void renamedFrom(Path project, String started) throws IOException {
    var files = project.resolve("build/proptastic");
    var manifest = files.resolve("properties.json");
    var lines = Files.readString(manifest);
    var now =
        lines.lines().filter(line -> line.contains("#followsTheLeapYearRule()\"")).toList().get(0);
    var old = now.replace("followsTheLeapYearRule", "leapYearsFollowTheRule");
    Files.writeString(manifest, lines.replace(now, now + "\n" + old));
    var passed =
        Files.readString(Event.file(files, FOLLOWS))
            .replace("followsTheLeapYearRule", "leapYearsFollowTheRule")
            .replace("2026-12-03T07:02:19.397Z", started);
    Files.writeString(Event.file(files, "calendar.CalendarTest#leapYearsFollowTheRule()"), passed);
  }

  @Test
  void aPropertyRenamedSinceItsLastRunIsSaidNotToHaveRun() throws IOException {
    var project = project(dir);
    renamedFrom(project, "2026-12-01T09:00:00.000Z");
    assertThat(explain(project).stdout())
        .contains(
            " CalendarTest#leapYearsFollowTheRule      didn't run:"
                + " CalendarTest#followsTheLeapYearRule is at its line now ·"
                + " calendar/CalendarTest.java:13\n");
    assertThat(explain(project, "leapYearsFollowTheRule").stdout())
        .contains(
            "NOT RUN",
            "last run: none since CalendarTest#followsTheLeapYearRule took its line, and this test"
                + " is named nowhere in its file\n",
            "its last event, from 2026-12-01T09:00:00.000Z, is from before\n",
            " Next: proptastic explain 'CalendarTest#followsTheLeapYearRule'\n");
    var line = explain(project, "leapYearsFollowTheRule", "--format=jsonl").stdout();
    var read = JsonMapper.builder().build().readTree(line.stripTrailing());
    assertThat(read.get("event").isNull()).isTrue();
    assertThat(read.get("replacedBy").asString()).isEqualTo("CalendarTest#followsTheLeapYearRule");
  }

  /** Each line is what its schema describes, and has no field the schema doesn't name. */
  @Test
  void eachLineIsTheContractsSchema() throws IOException {
    var project = project(dir);
    keptAndProposed(project);
    renamedFrom(project, "2026-12-01T09:00:00.000Z");
    var json = JsonMapper.builder().build();
    var described = json.readTree(Path.of("../contract/schemas/explain/v1.json").toFile());
    var schema =
        SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12).getSchema(described);
    var lines = explain(project, "--format=jsonl").stdout().lines().toList();
    assertThat(lines).hasSize(4);
    for (var line : lines) {
      assertThat(schema.validate(line, InputFormat.JSON)).isEmpty();
      assertThat(json.readTree(line).propertyNames())
          .containsExactlyElementsOf(described.get("properties").propertyNames());
    }
  }

  @Test
  void aPropertyThatRanAfterTheOneAtItsLineKeepsItsLastRun() throws IOException {
    var project = project(dir);
    renamedFrom(project, "2026-12-04T09:00:00.000Z");
    assertThat(explain(project).stdout())
        .contains(" CalendarTest#leapYearsFollowTheRule      passed 100 tries");
  }

  @Test
  void aPropertyStillNamedInItsFileKeepsItsLastRun() throws IOException {
    var project = project(dir);
    renamedFrom(project, "2026-12-01T09:00:00.000Z");
    var source = project.resolve("src/test/java/calendar/CalendarTest.java");
    Files.writeString(source, Files.readString(source) + "// leapYearsFollowTheRule\n");
    assertThat(explain(project).stdout())
        .contains(" CalendarTest#leapYearsFollowTheRule      passed 100 tries");
  }

  @Test
  void aTestIsNamedAsAWordOfItsSourceNotWithinALongerOne() {
    assertThat(Replaced.namedIn("void sorts() {}", "sorts")).isTrue();
    assertThat(Replaced.namedIn("sorts", "sorts")).isTrue();
    assertThat(Replaced.namedIn("void sortsTwice() {}", "sorts")).isFalse();
    assertThat(Replaced.namedIn("void resorts() {}", "sorts")).isFalse();
  }

  @Test
  void aProjectWithNoRunYetSaysToRunOne() throws IOException {
    var project = project(dir);
    try (Stream<Path> files = Files.walk(project.resolve("build/proptastic"))) {
      for (var file : files.sorted(java.util.Comparator.reverseOrder()).toList()) {
        Files.delete(file);
      }
    }
    assertThat(explain(project).stdout())
        .isEqualTo(
            "proptastic knows no property here yet: a first run registers them.\n\n Next:"
                + " proptastic run\n");
    assertThatThrownBy(() -> explain(project, "sorts"))
        .hasMessageContaining("there's no property sorts yet");
  }

  @Test
  void aPropertyItDoesntKnowIsSaidWithTheCloseName() {
    var project = project(dir);
    assertThatThrownBy(() -> explain(project, "followsTheLeapYearRul"))
        .hasMessageContaining("There's one called followsTheLeapYearRule.");
  }

  @Test
  void aPluginWritesEachCommandItOffersItsOwnWay() throws IOException {
    var project = project(dir);
    var gradle = new Spelling("./gradlew proptastic", Spelling.Style.TASK, "");
    var options = Options.of(Map.of("property", List.of("novemberHas30Days")));
    var explain =
        new Explain(
            options,
            List.of("explain", "--property=novemberHas30Days"),
            new Run.Said("concise", false, gradle));
    assertThat(explain.answer(explain.plan(modules(project)), project).stdout())
        .contains(
            " Next: ./gradlew proptasticExample -Pproptastic.id=c890c8808 · ./gradlew"
                + " proptasticExample -Pproptastic.id=c890c8808 -Pproptastic.propose"
                + " -Pproptastic.reason=\"<why>\"\n");
    var outcome =
        Options.of(
            Map.of("property", List.of("followsTheLeapYearRule"), "outcome", List.of("lep")));
    var mistyped =
        new Explain(
            outcome,
            List.of("explain", "--property=followsTheLeapYearRule", "--outcome=lep"),
            new Run.Said("concise", false, gradle));
    assertThatThrownBy(() -> mistyped.answer(mistyped.plan(modules(project)), project))
        .hasMessageEndingWith(
            "\n  ./gradlew proptasticExplain -Pproptastic.property=followsTheLeapYearRule"
                + " -Pproptastic.outcome=leap");
    var listed =
        new Explain(
            Options.of(Map.of()), List.of("explain"), new Run.Said("concise", false, gradle));
    assertThat(listed.answer(listed.plan(modules(project)), project).stdout())
        .endsWith(
            " Next: ./gradlew proptasticExplain"
                + " -Pproptastic.property='CalendarTest#everyMonthHasAtLeast28Days'\n");
  }
}
