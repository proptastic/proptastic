package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@code fuzz} end to end, as proptastic-rs's {@code tests/fuzz.rs} holds the CLI to it, on what a
 * real coverage-guided search of a Gradle build left: proptastic's {@code codec.HeaderReader}
 * ({@code cli/magic}), and each line its worker said. The JVM is a stand-in worker that speaks
 * protocol 1 as its {@code fake-worker} file says, replaying that search; what {@code fuzz} prints
 * is held to proptastic-rs's {@code docs/fuzz.md}, byte for byte.
 *
 * <p>What reads and prints a search, in this JVM; FuzzTest, in the integration tier, starts the
 * worker.
 */
class FuzzReportTest {
  /** The worker: protocol 1, as {@code fake-worker} says it goes. */
  private static final String WORKER =
      """
      #!/bin/sh
      FAKE_WORKER=$(cat fake-worker 2>/dev/null)
      FAKE_FILES=$(cat fake-files)
      printf '%s\\n' "$@" > worker-args.txt
      for arg in "$@"; do case $arg in --dir=*) dir=${arg#--dir=};; esac; done
      case "$FAKE_WORKER" in
        notready) printf 'NOT-READY\\tthe agent adds no coverage: put ;coverage after its packages\\n'; exit 0;;
        silent) exit 0;;
      esac
      case "$FAKE_WORKER" in
        counted) printf 'READY\\t0.1.0\\t1\\t25\\tpoints,coverage\\ttries\\n';;
        *) printf 'READY\\t0.1.0\\t1\\t25\\tpoints,coverage\\n';;
      esac
      while IFS="$(printf '\\t')" read -r command id test seed millis tries; do
        case "$command" in
          FUZZ)
            printf '%s %s %s%s\\n' "$id" "$test" "$millis" "${tries:+ $tries}" >> fuzzed.txt
            printf '%s\\n' "$seed" >> seeds.txt
            printf 'STARTED\\t%s\\t0\\n' "$id"
            case "$FAKE_WORKER:$test" in
              found:*) ;;
              stop:*) printf 'PROGRESS\\t25087\\t25087\\t1\\t3\\t3\\t43\\n';;
              *aShortHeaderIsNone) printf 'PROGRESS\\t22447\\t22447\\t2\\t5\\t5\\t37\\n';;
              *) printf 'PROGRESS\\t17263\\t17263\\t6\\t20\\t11\\t43\\n';;
            esac
            case "$FAKE_WORKER" in
              found)
                mkdir -p "$dir/events" "$dir/counterexamples"
                for event in "$FAKE_FILES"/events/*.json; do
                  sed 's/"started":"[^"]*"/"started":"2999-01-01T00:00:00.000Z"/' "$event" \\
                    > "$dir/events/$(basename "$event")"
                done
                cp "$FAKE_FILES"/counterexamples/* "$dir/counterexamples/"
                printf 'FOUND\\tc657fb13a\\t3112\\n';;
              hang) mkdir -p "$dir/fuzz"; echo "202/255 254/255" > "$dir/fuzz/hang-1a2b3c4d"; exit 3;;
              crash) mkdir -p "$dir/fuzz"; echo "1/255" > "$dir/fuzz/crash-9f8e7d6c"; exit 1;;
              before) printf 'ERROR\\t%s failed before its search: / by zero\\n' "$test";;
              notprop) printf 'NOT-A-PROPERTY\\t%s\\n' "$test";;
              unstarted) printf 'UNSTARTED\\tno test %s\\n' "$test";;
              broken) printf 'ERROR\\tthe search broke: java.lang.OutOfMemoryError\\n';;
              stop) ;;
              *) case "$test" in
                   *aShortHeaderIsNone) printf 'SEARCHED\\t53318\\t53318\\t2\\t5\\t37\\n';;
                   *) printf 'SEARCHED\\t30327\\t30327\\t6\\t11\\t43\\n';;
                 esac;;
            esac;;
          STOP) printf 'SEARCHED\\t30123\\t30123\\t1\\t3\\t43\\n';;
          HALT) exit 0;;
        esac
      done
      """;

  /**
   * The first draws of {@code 0x5eed}'s streams, by decision 169's split, worked out apart from the
   * code: worker 0's, then worker 1's. Every edition's split gives these.
   */
  private static final String[] WORKER_0 = {"0x1282c5cd2debcee8", "0xbed30645e847c38c"};

  @TempDir Path temp;

  /** A Gradle build of its own, its properties registered, the worker {@code worker}. */
  private Module project(String worker) throws IOException {
    var dir = temp.toRealPath().resolve("magic");
    var files = dir.resolve("build/proptastic");
    Files.createDirectories(files);
    Files.copy(Fixtures.dir("cli/magic/properties.json"), files.resolve("properties.json"));
    var java = dir.resolve("jdk/bin/java");
    Files.createDirectories(java.getParent());
    Files.writeString(java, WORKER);
    Files.setPosixFilePermissions(java, PosixFilePermissions.fromString("rwxr-xr-x"));
    Files.writeString(dir.resolve("fake-worker"), worker);
    Files.writeString(dir.resolve("fake-files"), Fixtures.dir("cli/magic").toString());
    return new Module(dir, files);
  }

  /** What {@code fuzz} was asked, as the CLI's words. */
  private static Fuzz fuzz(String... words) {
    var given = new LinkedHashMap<String, List<String>>();
    var args = new ArrayList<String>(List.of("fuzz"));
    for (var word : words) {
      args.add(word);
      var option = word.substring(2).split("=", 2);
      given
          .computeIfAbsent(option[0], name -> new ArrayList<>())
          .add(option.length > 1 ? option[1] : "true");
    }
    var said = new Run.Said(given.containsKey("format") ? "jsonl" : "concise", false, Spelling.CLI);
    return new Fuzz(Options.of(given), args, said, Map.of());
  }

  /** What a search said and answered. */
  private record Answered(List<String> said, Run.Answer answer, Report report) {}

  private static Answered answered(
      Fuzz fuzz, Module module, Fuzz.Plan plan, Searched searched, List<String> said) {
    var report = new Report();
    report.setProject(module.dir().toString(), "gradle");
    report.setStarted("2026-12-04T01:21:47.000Z", 0);
    var where = new Run.Where(List.of(module), module.files(), module.dir(), "0.1.0");
    return new Answered(said, fuzz.answer(searched, plan, report, where), report);
  }

  /** {@code text} with how long it searched as {@code 1.0s}, which a real run can't hold still. */
  private static String steady(String text) {
    return text.replaceAll("searched [0-9.]+[smh][0-9ms]*", "searched 1.0s");
  }

  /** The events a round of the build wrote: {@code names}, from the fixture's. */
  private static void round(Module module, String... names) throws IOException {
    var events = module.files().resolve("events");
    Files.createDirectories(events);
    for (var name : names) {
      var text = Files.readString(Fixtures.dir("cli/magic/events").resolve(name));
      Files.writeString(
          events.resolve(name),
          text.replaceAll("\"started\":\"[^\"]*\"", "\"started\":\"2999-01-01T00:00:00.000Z\""));
    }
    try (Stream<Path> saved = Files.list(Fixtures.dir("cli/magic/counterexamples"))) {
      var counterexamples = Files.createDirectories(module.files().resolve("counterexamples"));
      for (var file : saved.toList()) {
        Files.copy(file, counterexamples.resolve(file.getFileName()));
      }
    }
  }

  @Test
  void aRoundThatFindsACounterexampleEndsTheSearch() throws IOException {
    var module = project("round");
    var fuzz = fuzz("--for=5s", "--only=anyBytesReadAsAHeaderOrNone", "--report=none");
    var plan = fuzz.plan(List.of(module));
    round(module, "codec.HeaderTest_anyBytesReadAsAHeaderOrNone__-d2ab149e.json");
    var passed = new Run.Built(true, "", List.of());
    var searched = Rounds.read(plan, new Rounds.Round("why", 0, "./gradlew test"), passed);
    var found = answered(fuzz, module, plan, searched, List.of());
    assertThat(found.answer().exit()).isEqualTo(1);
    assertThat(found.answer().stdout()).contains("counterexample c657fb13a");
    assertThat(steady(found.answer().stdout()))
        .endsWith(
            "searched 1.0s · 3,112 tries · seed " + plan.seedShown() + " · found c657fb13a\n");
    var jsonl = fuzz("--for=5s", "--only=anyBytesReadAsAHeaderOrNone", "--format=jsonl");
    var lines =
        answered(
                jsonl,
                module,
                plan,
                Rounds.read(plan, new Rounds.Round("why", 0, "x"), passed),
                List.of())
            .answer()
            .stdout()
            .lines()
            .toList();
    assertThat(lines.get(lines.size() - 1))
        .contains("\"reason\":\"run-finished\"")
        .contains("\"exitCode\":1");
  }

  @Test
  void aRoundSaysEachPropertysFindAndEachThatAlreadyFailed() throws IOException {
    var module = project("round");
    var fuzz = fuzz("--for=5s", "--report=none");
    var plan = fuzz.plan(List.of(module));
    var any = "codec.HeaderTest_anyBytesReadAsAHeaderOrNone__-d2ab149e.json";
    var other = "codec.HeaderTest_aShortHeaderIsNone__-57cc2e7b.json";
    round(module, any);
    var events = module.files().resolve("events");
    var failed = Files.readString(events.resolve(any));
    Files.writeString(
        events.resolve(other), failed.replace("anyBytesReadAsAHeaderOrNone", "aShortHeaderIsNone"));
    var built = new Run.Built(false, "", List.of("BUILD FAILED"));
    var round = new Rounds.Round("why", 0, "./gradlew test");
    var both = answered(fuzz, module, plan, Rounds.read(plan, round, built), List.of());
    assertThat(both.answer().exit()).isEqualTo(1);
    assertThat(both.answer().stdout()).endsWith(" · found 2 counterexamples\n");
    // the other failed on its saved counterexample, before any try
    Files.writeString(
        events.resolve(other),
        Files.readString(events.resolve(other)).replaceFirst("\"tries\":[0-9]+", "\"tries\":0"));
    var known = answered(fuzz, module, plan, Rounds.read(plan, round, built), List.of());
    assertThat(known.answer().exit()).isEqualTo(1);
    assertThat(known.answer().stdout())
        .contains(" ! HeaderTest#aShortHeaderIsNone already fails, so fuzz didn't search it")
        .endsWith(" · found c657fb13a · 1 property already failing\n");
    // the find alone is there next time, in the corpus: nothing new
    Files.writeString(
        events.resolve(any), failed.replace("\"fromCorpus\":false", "\"fromCorpus\":true"));
    assertThat(Rounds.read(plan, round, built).exit()).isEqualTo(3);
  }

  @Test
  void aRoundWhoseBuildFailedSaysItsLastLines() throws IOException {
    var module = project("broken");
    var fuzz = fuzz("--for=5s", "--only=aShortHeaderIsNone");
    var plan = fuzz.plan(List.of(module));
    var failed = new Run.Built(false, "", List.of("BUILD FAILED"));
    var searched = Rounds.read(plan, new Rounds.Round("why", 0, "./gradlew test"), failed);
    assertThatThrownBy(() -> answered(fuzz, module, plan, searched, List.of()))
        .isInstanceOfSatisfying(
            Failure.class,
            failure -> {
              assertThat(failure.code().exit()).isEqualTo(3);
              assertThat(failure.said())
                  .startsWith("the build failed in a round, and no property did")
                  .contains("  BUILD FAILED")
                  .endsWith("run it as proptastic did:\n  ./gradlew test");
            });
  }

  @Test
  void aSeedFixedInAChainOrABadOptionIsRefused() throws IOException {
    var module = project("refused");
    var manifest = module.files().resolve("properties.json");
    Files.writeString(
        manifest,
        Files.readString(manifest).replaceFirst("\"seeded\":\"random\"", "\"seeded\":\"chain\""));
    var fuzz = fuzz("--for=1s");
    var plan = fuzz.plan(List.of(module));
    assertThatThrownBy(() -> fuzz.refuseFixedSeed(plan))
        .isInstanceOfSatisfying(
            Failure.class,
            failure -> {
              assertThat(failure.code().exit()).isEqualTo(2);
              assertThat(failure.said())
                  .contains("fixes its seed in its chain")
                  .contains("To search the others:\n  proptastic fuzz --only=");
            });
    assertThatThrownBy(() -> fuzz("--workers=0").plan(List.of(module)))
        .hasMessageContaining("--workers takes how many workers search at once");
    assertThatThrownBy(() -> fuzz("--for=soon").plan(List.of(module)))
        .hasMessage("--for takes a duration, such as 90s, 30m, 2h or PT30M, not soon");
  }

  @Test
  void theSearchsTimeIsAShortOrAnIso8601Duration() throws IOException {
    var modules = List.of(project("refused"));
    assertThat(fuzz("--for=PT30M").plan(modules).budget())
        .contains(java.time.Duration.ofMinutes(30));
    assertThat(fuzz("--for=pt1m30s").plan(modules).budget())
        .contains(java.time.Duration.ofSeconds(90));
    assertThat(fuzz("--for=90s").plan(modules).budget()).contains(java.time.Duration.ofSeconds(90));
    for (var none : List.of("0m", "PT0S", "-PT30M", "PT-1S", "P", "30", "30d")) {
      assertThatThrownBy(() -> fuzz("--for=" + none).plan(modules))
          .hasMessage("--for takes a duration, such as 90s, 30m, 2h or PT30M, not " + none);
    }
  }

  @Test
  void aCountAloneSetsARoundNoBudget() throws IOException {
    var module = project("notready");
    var plan = fuzz("--tries=5000", "--seed=0x5eed").plan(List.of(module));
    assertThat(Rounds.variables(plan, "proptastic"))
        .containsEntry("PROPTASTIC_TRIES", "5000")
        .containsEntry("PROPTASTIC_SEED", WORKER_0[0])
        .doesNotContainKey("PROPTASTIC_BUDGET");
  }

  @Test
  void aSeedWithoutItsHexIsRefusedBeforeAnyManifest() throws IOException {
    assertThatThrownBy(() -> fuzz("--seed=5eed", "--for=1s").plan(List.of()))
        .isInstanceOfSatisfying(
            Failure.class,
            failure -> {
              assertThat(failure.code()).isEqualTo(Failure.Code.OPTION_VALUE);
              assertThat(failure.said())
                  .isEqualTo(
                      "--seed takes 0x and up to 16 hex digits, as a failure prints the seed, not"
                          + " 5eed.\n  proptastic fuzz --seed=0x5eed --for=1s");
            });
    assertThatThrownBy(() -> fuzz("--seed=seed").plan(List.of()))
        .hasMessage(
            "--seed takes 0x and up to 16 hex digits, as a failure prints the seed, not seed");
    var drawn = fuzz("--for=1s").plan(List.of(project("searched")));
    assertThat(drawn.seedShown()).matches("0x[0-9a-f]{1,16}");
  }

  @Test
  void aTimeAndACountAreSaidAsAPersonSaysThem() {
    assertThat(Live.elapsed(java.time.Duration.ofMillis(2_540))).isEqualTo("2.5s");
    assertThat(Live.elapsed(java.time.Duration.ofSeconds(45))).isEqualTo("45s");
    assertThat(Live.elapsed(java.time.Duration.ofMinutes(31))).isEqualTo("31m");
    assertThat(Live.elapsed(java.time.Duration.ofSeconds(61))).isEqualTo("1m01s");
    assertThat(Live.elapsed(java.time.Duration.ofMinutes(72))).isEqualTo("1h12m");
    assertThat(Live.elapsed(java.time.Duration.ofHours(2))).isEqualTo("2h");
    assertThat(Live.count(1_204)).isEqualTo("1,204");
    assertThat(Live.count(2_100_000)).isEqualTo("2.1M");
    assertThat(Fuzz.duration("500ms")).isEqualTo(java.time.Duration.ofMillis(500));
    assertThat(Fuzz.duration("2h")).isEqualTo(java.time.Duration.ofHours(2));
    assertThat(Fuzz.duration("PT30S")).isEqualTo(java.time.Duration.ofSeconds(30));
    assertThat(Fuzz.duration("P1DT2H")).isEqualTo(java.time.Duration.ofHours(26));
    assertThat(Fuzz.duration("-PT30S")).isEqualTo(java.time.Duration.ZERO);
    assertThat(Fuzz.duration("soon")).isEqualTo(java.time.Duration.ZERO);
    assertThat(Fuzz.covered("com.example, org/x/,")).isEqualTo("com/example/,org/x/");
    assertThat(Fuzz.covered("")).isEmpty();
  }

  @Test
  void theWorkerAndTheAgentAreThisJarsOwn() throws IOException {
    var jars = Guided.Jars.of(temp.resolve("jars"));
    assertThat(jars.agent().getFileName().toString())
        .isEqualTo("proptastic-agent-" + jars.version() + ".jar");
    try (var agent = new java.util.jar.JarFile(jars.agent().toFile());
        var fuzz = new java.util.jar.JarFile(jars.fuzz().toFile())) {
      assertThat(agent.getManifest().getMainAttributes().getValue("Premain-Class"))
          .isEqualTo("io.proptastic.agent.Agent");
      assertThat(fuzz.getManifest().getMainAttributes().getValue("Main-Class"))
          .isEqualTo("io.proptastic.fuzz.Worker");
    }
  }
}
