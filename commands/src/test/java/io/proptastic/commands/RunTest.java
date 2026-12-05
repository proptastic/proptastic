package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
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
            "statistics", List.of(""));
    assertThat(run("run", options).variables("./gradlew proptasticRun -Pproptastic."))
        .containsExactly(
            Map.entry("PROPTASTIC_COMMANDS", "./gradlew proptasticRun -Pproptastic."),
            Map.entry("PROPTASTIC_SEED", "0x5eed"),
            Map.entry("PROPTASTIC_TRIES", "0"),
            Map.entry("PROPTASTIC_SHRINK", "false"),
            Map.entry("PROPTASTIC_STATISTICS", "on"));
    assertThatThrownBy(
            () -> run("run", Map.of("replay", List.of(""), "tries", List.of("5"))).variables("x"))
        .hasMessage(
            "--replay runs no new tries, so it doesn't go with --tries=5: give one or the other.");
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
}
