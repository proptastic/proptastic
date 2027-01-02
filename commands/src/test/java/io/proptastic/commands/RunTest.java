package io.proptastic.commands;

import static io.proptastic.Proptastic.booleans;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.integers;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@code run} around a build, as a plugin runs it: the build here is a copy of the files a real run
 * of the CLI left, its answer held to proptastic-rs's {@code docs/run.md} captures.
 */
class RunTest {
  private static final Run.Said CLI = new Run.Said("full", false, Spelling.CLI);

  /** A report of the last run's, one of its properties failing, as Surefire writes it. */
  private static final String LAST_RUNS_REPORT =
      """
      <?xml version="1.0" encoding="UTF-8"?>
      <testsuite name="com.example.PrevTest" tests="1" failures="1">
        <testcase name="sorts" classname="com.example.PrevTest">
          <failure message="sort broke" type="java.lang.AssertionError"/>
        </testcase>
      </testsuite>
      """;

  /** A report of this run's, one of its properties failing, as Surefire writes it. */
  private static final String THIS_RUNS_REPORT =
      """
      <?xml version="1.0" encoding="UTF-8"?>
      <testsuite name="com.example.ThisTest" tests="1" failures="1">
        <testcase name="reverses" classname="com.example.ThisTest">
          <failure message="reverse broke" type="java.lang.AssertionError"/>
        </testcase>
      </testsuite>
      """;

  private static Run run(String line, Map<String, List<String>> options) {
    return new Run(Options.of(options), List.of(line.split(" ")), CLI);
  }

  /** The project's files as the run of {@code fixture} left them. */
  private static void ran(String fixture, Path files) throws IOException {
    var from = Fixtures.dir("cli/" + fixture);
    try (Stream<Path> all = Files.walk(from)) {
      for (var file : all.filter(Files::isRegularFile).toList()) {
        var to = files.resolve(from.relativize(file).toString());
        Files.createDirectories(to.getParent());
        Files.copy(file, to);
      }
    }
  }

  private static Report report(String ran) {
    var report = new Report();
    report.ran = ran;
    report.started = "2026-01-01T00:00:00.000Z";
    return report;
  }

  @Test
  void aSeedWithoutItsHexIsRefusedBeforeAnyManifest() {
    var given = Map.of("seed", List.of("5eed"), "tries", List.of("5"));
    assertThatThrownBy(() -> run("run --seed=5eed --tries=5", given).plan(List.of()))
        .isInstanceOfSatisfying(
            Failure.class,
            failure -> {
              assertThat(failure.code()).isEqualTo(Failure.Code.OPTION_VALUE);
              assertThat(failure.said())
                  .isEqualTo(
                      "--seed takes 0x and up to 16 hex digits, as a failure prints the seed, not"
                          + " 5eed.\n  proptastic run --seed=0x5eed --tries=5");
            });
    var whole = Map.of("seed", List.of("0x5eed"));
    assertThat(run("run --seed=0x5eed", whole).plan(List.of()).chosen()).isEmpty();
  }

  @Test
  void aFirstRunRunsEveryTestAndRegistersThePropertiesItFinds(@TempDir Path project)
      throws IOException {
    var files = project.resolve("build/proptastic");
    var modules = List.of(new Module(project, files));
    var run = run("run", Map.of());
    var plan = run.plan(modules);
    assertThat(plan.first()).isTrue();
    ran("quickstart/first", files);
    var where = new Run.Where(modules, files, project, "1.0.0");
    var answer =
        run.after(
            plan, report("./gradlew test --rerun"), new Run.Built(false, "", List.of()), where);
    assertThat(answer.exit()).isEqualTo(1);
    assertThat(answer.stdout()).isEqualTo(RunDocsTest.documented("first"));
    assertThat(files.resolve("report/index.html")).exists();
  }

  @Test
  void eventsFromBeforeTheBuildStartedArentThisRuns(@TempDir Path project) throws IOException {
    var files = project.resolve("build/proptastic");
    var modules = List.of(new Module(project, files));
    ran("quickstart/passes", files);
    var run = run("run", Map.of("report", List.of("none")));
    var report = report("./gradlew test");
    report.started = "2999-01-01T00:00:00.000Z";
    var where = new Run.Where(modules, files, project, "1.0.0");
    assertThatThrownBy(
            () -> run.after(run.plan(modules), report, new Run.Built(true, "", List.of()), where))
        .hasMessage(
            "./gradlew test passed, and none of the properties chosen ran: SortTest#sortKeepsSize()."
                + " If they're gone or renamed, delete the manifest, properties.json, and run again"
                + " to register the properties afresh.");
  }

  /** A property that gave up failed, so the run exits 1, never 3 with the build blamed. */
  @Test
  void aPropertyThatFailedWithNoCounterexampleExitsOne(@TempDir Path project) throws IOException {
    var files = project.resolve("build/proptastic");
    var modules = List.of(new Module(project, files));
    ran("quickstart/passes", files);
    var ended = EventTest.text(Fixtures.dir("events/failed-a-health-check.json"));
    Files.writeString(Event.file(files, "SortTest#sortKeepsSize()"), ended);
    var run = run("run", Map.of());
    var report = report("./gradlew test");
    var where = new Run.Where(modules, files, project, "1.0.0");
    var answer = run.after(run.plan(modules), report, new Run.Built(false, "", List.of()), where);
    assertThat(answer.exit()).isEqualTo(1);
    assertThat(answer.stderr()).isEmpty();
    assertThat(answer.stdout()).contains("  ✗ SortTest#evens  failed with no counterexample\n");
    assertThat(Files.readString(files.resolve("report/report.json")))
        .contains("\"verdict\": \"failed\"", "\"failed\": 1,");
  }

  @Test
  void aBuildThatFailedWithNoPropertyFailingExitsThree(@TempDir Path project) throws IOException {
    var files = project.resolve("build/proptastic");
    var modules = List.of(new Module(project, files));
    ran("quickstart/passes", files);
    var run =
        new Run(
            Options.of(Map.of("report", List.of("none"))),
            List.of("run"),
            new Run.Said("agent", false, Spelling.CLI));
    var where = new Run.Where(modules, files, project, "1.0.0");
    var built = new Run.Built(false, "It exited with 1", List.of("BUILD FAILED"));
    var answer = run.after(run.plan(modules), report("./gradlew test"), built, where);
    assertThat(answer.exit()).isEqualTo(3);
    assertThat(answer.stderr())
        .isEqualTo(
            "proptastic: the build failed, and no property did: a test that isn't a property"
                + " failed, or the build did.\nIt exited with 1. Its last lines:\n  BUILD FAILED\n"
                + "To see why, run it as proptastic did:\n  ./gradlew test\n");
    assertThat(answer.stdout())
        .startsWith(
            "{\"schema\":\"proptastic.events/v1\",\"reason\":\"run-failed\",\"code\":\"host-failed\",")
        .contains("\"help\":[{\"command\":\"./gradlew test\",\"applicability\":\"exact\"}]")
        .endsWith(
            ",\"exitCode\":3,\"rendered\":"
                + JsonOut.write(answer.stderr())
                + ",\"edition\":\"java\"}\n");
  }

  @Test
  void theSettingsAskedForReachTheTestsAsTheirVariables() {
    var options =
        Map.of(
            "seed", List.of("0x5eed"),
            "replay", List.of(""),
            "no-shrink", List.of(""),
            "statistics", List.of(""),
            "tokens", List.of(""));
    assertThat(run("run", options).variables("./gradlew proptasticRun -Pproptastic."))
        .containsExactly(
            Map.entry("PROPTASTIC_COMMANDS", "./gradlew proptasticRun -Pproptastic."),
            Map.entry("PROPTASTIC_SEED", "0x5eed"),
            Map.entry("PROPTASTIC_TRIES", "0"),
            Map.entry("PROPTASTIC_SHRINK", "false"),
            Map.entry("PROPTASTIC_STATISTICS", "on"),
            Map.entry("PROPTASTIC_TOKENS", "on"));
    assertThatThrownBy(
            () -> run("run", Map.of("replay", List.of(""), "tries", List.of("5"))).variables("x"))
        .hasMessage(
            "--replay runs no new tries, so it doesn't go with --tries=5: give one or the other.");
  }

  @Test
  void aReplayTokenReachesTheTestsInPlaceOfNoTries() {
    var only = List.of("SortTest#sorts()");
    var token = "pt1_50f2b393_1_z3";
    var asked = Map.of("replay", List.of(token), "only", only);
    assertThat(run("run", asked).variables("proptastic"))
        .containsExactly(
            Map.entry("PROPTASTIC_COMMANDS", "proptastic"), Map.entry("PROPTASTIC_REPLAY", token));
    assertThat(Options.args("run", Options.of(asked)))
        .containsExactly("run", "--only=SortTest#sorts()", "--replay=" + token);
    // a flag as a build plugin gives it
    assertThat(Options.args("run", Options.of(Map.of("replay", List.of("true")))))
        .containsExactly("run", "--replay");
    var at = Map.of("replay", List.of(token), "at", List.of("SortTest.java:9"));
    assertThat(run("run", at).variables("proptastic")).containsEntry("PROPTASTIC_REPLAY", token);
    assertThatThrownBy(
            () -> run("run", Map.of("replay", List.of("yes"), "only", only)).plan(List.of()))
        .hasMessage(
            "--replay takes nothing, or a whole replay token, as a failure prints it, pt1_ and what"
                + " follows, not yes.");
    assertThatThrownBy(() -> run("run", Map.of("replay", List.of(token))).plan(List.of()))
        .hasMessage(
            "--replay with a token runs one property's input: say which property with --only or"
                + " --at, as the failure's replay line does.");
  }

  /** A run that passes with no property in it is no pass, and says what would say why. */
  @Test
  void aRunThatHadNoPropertySaysWhatSaysWhy(@TempDir Path project) {
    var modules = List.of(new Module(project, project.resolve("build/proptastic")));
    var where = new Run.Where(modules, project.resolve("build/proptastic"), project, "1.0.0");
    var gradle = new Spelling("./gradlew proptastic", Spelling.Style.TASK, "");
    var built = new Run.Built(true, "", List.of());
    for (var spelling : List.of(Spelling.CLI, gradle)) {
      var said = new Run.Said("full", false, spelling);
      var run = new Run(Options.of(Map.of()), List.of("run"), said);
      assertThatThrownBy(() -> run.after(run.plan(modules), report("./gradlew test"), built, where))
          .hasMessage(
              "./gradlew test ran every test, and none was a property: no test called forAll, so"
                  + " there's nothing for proptastic to run.\nTo see why: "
                  + (spelling.equals(gradle) ? "./gradlew proptasticDoctor" : "proptastic doctor"));
    }
  }

  @Test
  void stoppedSaysHowToRunItAgainTheBuildsWay() {
    assertThat(run("run --only=A#b() --seed=0x1", Map.of()).stopped())
        .isEqualTo(
            "proptastic: stopped with Ctrl-C, so the build was stopped and nothing it left is"
                + " reported. To run it again:\n  proptastic run --only='A#b()' --seed=0x1\n");
    var gradle = new Spelling("./gradlew proptastic", Spelling.Style.TASK, "");
    var stopped =
        new Run(
                Options.of(Map.of()),
                List.of("run", "--only=A#b()"),
                new Run.Said("full", false, gradle))
            .stopped();
    assertThat(stopped).endsWith("\n  ./gradlew proptasticRun -Pproptastic.only='A#b()'\n");
  }

  /**
   * The report the last run left, written before this run began, is never read as this run's, in
   * whatever second the two runs fall; the report this run's build writes is read, whatever the
   * last run left beside it. A start rounded down to the second, as the Maven plugin's {@code
   * Build.built} did, reads a report the last run wrote in this run's own second.
   */
  @Test
  void aPreviousRunsReportIsNeverReadAsThisRuns(@TempDir Path project) throws IOException {
    var reports = project.resolve("surefire-reports");
    Files.createDirectories(reports);
    forAll(
            integers().atLeast(0).atMost(100_000),
            integers().atLeast(1).atMost(999),
            integers().atLeast(0).atMost(999),
            booleans())
        .id("stale-report-read-as-this-runs")
        .example(42, 500, 300, false)
        .tries(200)
        .check((second, beganOffset, wroteRaw, thisRunWrote) -> {
          cleared(reports);
          var wroteOffset = wroteRaw % beganOffset;
          var began = second * 1000L + beganOffset;
          var wrote = second * 1000L + wroteOffset;
          var stale = reports.resolve("TEST-com.example.PrevTest.xml");
          Files.writeString(stale, LAST_RUNS_REPORT);
          Files.setLastModifiedTime(stale, FileTime.from(Instant.ofEpochMilli(wrote)));
          // the snapshot the command takes before the build runs
          var before = Run.Before.of(List.of(reports));
          if (thisRunWrote) {
            // this run's build wrote a failing report of its own
            Files.writeString(reports.resolve("TEST-com.example.ThisTest.xml"), THIS_RUNS_REPORT);
          }
          var built = Run.Built.of(List.of(reports), before);
          assertThat(built.passed())
              .as(
                  "the last run's report was written at %d, this run began at %d, this run wrote a"
                      + " report: %b",
                  wrote, began, thisRunWrote)
              .isEqualTo(!thisRunWrote);
        });
  }

  /** Empties the report dir of its XML reports, so each try begins from the one it plants. */
  private static void cleared(Path dir) throws IOException {
    try (var left = Files.newDirectoryStream(dir, "*.xml")) {
      for (var report : left) {
        Files.delete(report);
      }
    }
  }
}
