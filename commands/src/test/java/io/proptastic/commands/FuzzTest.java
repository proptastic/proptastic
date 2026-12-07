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
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@code fuzz} end to end, as proptastic-rs's {@code tests/fuzz.rs} holds the CLI to it, on what a
 * real coverage-guided search of a Gradle build left: proptastic's {@code codec.HeaderReader}
 * ({@code cli/magic}), and each line its worker said. The JVM is a stand-in worker that speaks
 * protocol 1 as its {@code fake-worker} file says, replaying that search; what {@code fuzz} prints
 * is held to proptastic-rs's {@code docs/fuzz.md}, byte for byte.
 */
class FuzzTest {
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

  private static final String ANY = "codec.HeaderTest#anyBytesReadAsAHeaderOrNone()";
  private static final String SHORT = "codec.HeaderTest#aShortHeaderIsNone()";

  /**
   * The first draws of {@code 0x5eed}'s streams, by decision 169's split, worked out apart from the
   * code: worker 0's, then worker 1's. Every edition's split gives these.
   */
  private static final String[] WORKER_0 = {"0x1282c5cd2debcee8", "0xbed30645e847c38c"};

  private static final String[] WORKER_1 = {"0x59fe8d43528bb8ad", "0x1f1a2e9fa1c322e8"};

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
    return new Fuzz(Options.of(given), args, said);
  }

  /** What a search said and answered. */
  private record Answered(List<String> said, Run.Answer answer, Report report) {}

  /** A guided search by {@code fuzz} of {@code module}, on a JDK of {@code jdk}. */
  private static Answered guided(Fuzz fuzz, Module module, int jdk) {
    var plan = fuzz.plan(List.of(module));
    var said = new ArrayList<String>();
    var ready = Guided.ready(plan, (each, task) -> group(each, task, plan, jdk));
    var live = Live.asked(Optional.of("none"), Map.of(), said::add);
    var searched = Guided.search(plan, ready, live, said::add);
    return answered(fuzz, module, plan, searched, said);
  }

  private static Guided.Group group(Module module, Optional<String> task, Fuzz.Plan plan, int jdk) {
    var tests =
        new Guided.Tests(
            module.dir().resolve("jdk/bin/java"),
            Optional.of(jdk),
            List.of(module.dir().resolve("build/classes")));
    var jars =
        new Guided.Jars(
            Path.of("m2/proptastic-agent-0.1.0.jar"),
            Path.of("m2/proptastic-fuzz-0.1.0.jar"),
            "0.1.0");
    return Guided.group(module, task, tests, new Guided.Setup(jars, plan.cover(), "proptastic"));
  }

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

  private static String documented(String name) {
    return RunDocsTest.documented(Fixtures.dir("cli/fuzz.md"), name);
  }

  private static String lines(Path file) throws IOException {
    return Files.exists(file) ? Files.readString(file) : "";
  }

  @Test
  void aGuidedSearchFindsTheMagicBytesAndSaysWhatToRun() throws IOException {
    var module = project("found");
    var found =
        guided(
            fuzz("--for=20s", "--only=anyBytesReadAsAHeaderOrNone", "--seed=0x5eed"), module, 25);
    assertThat(found.answer().exit()).isEqualTo(1);
    assertThat(steady(found.answer().stdout())).isEqualTo(documented("found"));
    assertThat(found.said())
        .containsExactly(
            "fuzz: coverage-guided, counting branches in codec/: 1 worker, proptastic-fuzz 0.1.0"
                + " on JDK 25 · seed 0x5eed");
    var args = lines(module.dir().resolve("worker-args.txt"));
    assertThat(args)
        .startsWith("-javaagent:")
        .contains("proptastic-agent-0.1.0.jar=codec/;points,coverage\n-cp\n")
        .contains("proptastic-fuzz-0.1.0.jar\nio.proptastic.fuzz.Worker\n--dir=");
    assertThat(lines(module.dir().resolve("fuzzed.txt")))
        .isEqualTo(ANY + " codec.HeaderTest#anyBytesReadAsAHeaderOrNone 20000\n");
    var report = lines(module.files().resolve("report/report.json"));
    assertThat(report)
        .contains("\"command\": \"fuzz\"")
        .contains("\"guided\": true")
        .contains("\"tries\": 3112")
        .contains("\"seed\": \"0x5eed\"")
        // it found the bytes inside its first second, before the worker said any PROGRESS
        .contains("\"branchesReached\": 0")
        .contains("\"verdict\": \"failed\"");
  }

  @Test
  void aGuidedSearchThatFindsNothingCountsBranchesNeverAPass() throws IOException {
    var module = project("searched");
    var nothing = guided(fuzz("--for=4s", "--seed=0x5eed", "--report=none"), module, 25);
    assertThat(nothing.answer().exit()).isZero();
    assertThat(steady(nothing.answer().stdout())).isEqualTo(documented("nothing"));
    assertThat(lines(module.dir().resolve("fuzzed.txt")))
        .isEqualTo(
            SHORT
                + " codec.HeaderTest#aShortHeaderIsNone 2000\n"
                + ANY
                + " codec.HeaderTest#anyBytesReadAsAHeaderOrNone 2000\n");
    var two =
        guided(
            fuzz("--for=2s", "--workers=2", "--cover=codec,codec.io", "--report=none"), module, 25);
    assertThat(two.answer().stdout())
        .contains("83,645 tries · 11 of 43 branches in codec, codec/io");
    assertThat(two.said().get(0)).contains("2 workers");
  }

  @Test
  void triesStopASearchEarly() throws IOException {
    var module = project("stop");
    var stopped =
        guided(
            fuzz(
                "--for=2s",
                "--tries=50",
                "--only=aShortHeaderIsNone",
                "--seed=0x5eed",
                "--report=none"),
            module,
            25);
    assertThat(stopped.answer().exit()).isZero();
    assertThat(steady(stopped.answer().stdout()))
        .endsWith(
            "searched 1.0s · 30,123 tries · 3 of 43 branches in codec · seed 0x5eed · nothing"
                + " found\n");
  }

  @Test
  void withoutAWorkerItRunsTheBuildInRoundsAndSaysWhy() throws IOException {
    var module = project("notready");
    var fuzz = fuzz("--for=1500ms", "--only=aShortHeaderIsNone", "--seed=0x5eed");
    var plan = fuzz.plan(List.of(module));
    assertThatThrownBy(() -> group(module, Optional.empty(), plan, 17))
        .isInstanceOf(Guided.NotReady.class)
        .hasMessage("the test JDK is 17, and the agent needs 24");
    assertThatThrownBy(() -> Guided.ready(plan, (each, task) -> group(each, task, plan, 25)))
        .isInstanceOf(Guided.NotReady.class)
        .hasMessageContaining("the agent adds no coverage");
    assertThat(Rounds.variables(plan, "proptastic"))
        .containsEntry("PROPTASTIC_TRIES", "1000000000")
        .containsEntry("PROPTASTIC_CORPUS_RECORD", "true")
        .containsEntry("PROPTASTIC_BUDGET", "1500ms")
        .containsEntry("PROPTASTIC_SEED", WORKER_0[0]);
    assertThat(Rounds.first(plan, "why"))
        .isEqualTo("fuzz: host rounds, not coverage-guided: why · seed 0x5eed");
    var why = "the test JDK is 17, and the agent needs 24";
    round(module, "codec.HeaderTest_aShortHeaderIsNone__-57cc2e7b.json");
    var searched =
        Rounds.read(
            plan, new Rounds.Round(why, 0, "./gradlew test"), new Run.Built(true, "", List.of()));
    var rounds = answered(fuzz, module, plan, searched, List.of());
    assertThat(rounds.answer().exit()).isZero();
    assertThat(steady(rounds.answer().stdout())).isEqualTo(documented("rounds"));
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
  void aHangAndAFailureBeforeTheSearchAreSaid() throws IOException {
    var only = new String[] {"--for=5s", "--only=anyBytesReadAsAHeaderOrNone"};
    var hang = project("hang");
    assertThatThrownBy(() -> guided(fuzz(only), hang, 25))
        .isInstanceOfSatisfying(
            Failure.class,
            failure -> {
              assertThat(failure.code()).isEqualTo(Failure.Code.INPUT_HUNG);
              assertThat(failure.said())
                  .contains(
                      "ran past its limit, so the worker stopped; it's in"
                          + " build/proptastic/fuzz/hang-1a2b3c4d");
            });
    Files.writeString(hang.dir().resolve("fake-worker"), "before");
    assertThatThrownBy(() -> guided(fuzz(only), hang, 25))
        .isInstanceOfSatisfying(
            Failure.class,
            failure -> {
              assertThat(failure.code().exit()).isEqualTo(3);
              assertThat(failure.said()).contains("failed before its search began");
            });
  }

  @Test
  void aCrashOrASearchThatDidntRunIsANote() throws IOException {
    var said =
        Map.of(
            "crash", "the worker ended in the middle of HeaderTest#aShortHeaderIsNone",
            "notprop", "HeaderTest#aShortHeaderIsNone isn't a property",
            "unstarted", "HeaderTest#aShortHeaderIsNone didn't start: no test",
            "broken", "the search of HeaderTest#aShortHeaderIsNone went wrong");
    var module = project("crash");
    for (var worker : List.of("crash", "notprop", "unstarted", "broken")) {
      Files.writeString(module.dir().resolve("fake-worker"), worker);
      var noted =
          guided(fuzz("--for=2s", "--only=aShortHeaderIsNone", "--report=none"), module, 25);
      assertThat(noted.answer().exit()).as(worker).isZero();
      assertThat(noted.answer().stdout()).as(worker).contains(said.get(worker));
    }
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
        .hasMessage("--for takes a duration, such as 90s, 30m or 2h, not soon");
  }

  @Test
  void eachSearchsSeedIsItsWorkersNextDrawOfTheSeed() throws IOException {
    var module = project("searched");
    guided(fuzz("--for=2s", "--seed=0x5eed", "--report=none"), module, 25);
    assertThat(lines(module.dir().resolve("seeds.txt")))
        .isEqualTo(String.join("\n", WORKER_0) + "\n");
    Files.delete(module.dir().resolve("seeds.txt"));
    guided(fuzz("--for=2s", "--seed=0x5eed", "--workers=2", "--report=none"), module, 25);
    assertThat(lines(module.dir().resolve("seeds.txt")).lines())
        .containsExactlyInAnyOrder(WORKER_0[0], WORKER_1[0]);
  }

  @Test
  void aCountAloneSearchesEachPropertyOnceWithNoTimeLimit() throws IOException {
    var module = project("counted");
    var once = guided(fuzz("--tries=5000", "--seed=0x5eed", "--report=none"), module, 25);
    assertThat(once.answer().exit()).isZero();
    assertThat(lines(module.dir().resolve("fuzzed.txt")))
        .isEqualTo(
            SHORT
                + " codec.HeaderTest#aShortHeaderIsNone 0 5000\n"
                + ANY
                + " codec.HeaderTest#anyBytesReadAsAHeaderOrNone 0 5000\n");
    Files.delete(module.dir().resolve("fuzzed.txt"));
    guided(fuzz("--tries=5000", "--for=4s", "--report=none"), module, 25);
    assertThat(lines(module.dir().resolve("fuzzed.txt")))
        .contains(SHORT + " codec.HeaderTest#aShortHeaderIsNone 2000 5000\n");
  }

  @Test
  void anOlderWorkerIsGivenTimeItReadsAndStoppedAtTheCount() throws IOException {
    var module = project("searched");
    guided(fuzz("--tries=5000", "--report=none"), module, 25);
    assertThat(lines(module.dir().resolve("fuzzed.txt")))
        .isEqualTo(
            SHORT
                + " codec.HeaderTest#aShortHeaderIsNone 4294967295\n"
                + ANY
                + " codec.HeaderTest#anyBytesReadAsAHeaderOrNone 4294967295\n");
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
  void anInterruptionStopsTheSearchWhichSaysWhatItSearched() throws Exception {
    var module = project("stop");
    var fuzz = fuzz("--only=aShortHeaderIsNone", "--seed=0x5eed", "--report=none");
    var answered = new java.util.concurrent.atomic.AtomicReference<Answered>();
    var searching = new Thread(() -> answered.set(guided(fuzz, module, 25)));
    searching.start();
    var fuzzed = module.dir().resolve("fuzzed.txt");
    for (int wait = 0; wait < 400 && !Files.exists(fuzzed); wait++) {
      Thread.sleep(50);
    }
    Thread.sleep(500);
    searching.interrupt();
    searching.join();
    assertThat(answered.get().answer().exit()).isEqualTo(130);
    assertThat(steady(answered.get().answer().stdout())).isEqualTo(documented("ctrl-c"));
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

  @Test
  void aHeartbeatSaysHowTheSearchGoes() throws InterruptedException {
    var said = new ArrayList<String>();
    var live = Live.asked(Optional.empty(), Map.of("PROPTASTIC_HEARTBEAT", "1ms"), said::add);
    Thread.sleep(5);
    live.show(new Live.Now(4_400, Optional.of(new long[] {6, 9}), 12, "HeaderTest#reads"));
    assertThat(said).hasSize(1);
    assertThat(said.get(0))
        .startsWith("fuzz: searching ")
        .endsWith("4,400 tries · 6 of 9 branches · 12 kept · HeaderTest#reads");
    var quiet = new ArrayList<String>();
    Live.asked(Optional.empty(), Map.of("PROPTASTIC_HEARTBEAT", "0"), quiet::add)
        .show(Live.Now.NONE);
    assertThat(quiet).isEmpty();
  }
}
