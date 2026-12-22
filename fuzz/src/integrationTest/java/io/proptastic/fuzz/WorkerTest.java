package io.proptastic.fuzz;

import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.core.FileName;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Protocol 1's test kit (decision 70): a scripted CLI starts the worker as the CLI would, on this
 * module's test class path with the agent adding coverage to {@code io.proptastic.targets}, and
 * holds each answer to the protocol.
 */
// A test waits on a worker's answers with a blocking read, which an interrupt can't end: in a
// thread of its own, a test past its time fails, and stopping its worker ends the read.
@Timeout(value = 2, unit = TimeUnit.MINUTES, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class WorkerTest {
  private static final String PROPERTIES = "io.proptastic.targets.CodesProperties";

  private static final List<Process> STARTED = new ArrayList<>();

  /**
   * The project a worker runs in, each test's own, so no saved counterexample of another test's
   * replays first.
   */
  private static Path dir;

  /** Its proptastic directory, which a clean deletes. */
  private static Path build() {
    return dir.resolve("build/proptastic");
  }

  @org.junit.jupiter.api.BeforeEach
  void aFreshDirectory(@org.junit.jupiter.api.io.TempDir Path fresh) {
    dir = fresh;
  }

  @AfterEach
  void stopTheWorkers() {
    STARTED.forEach(Process::destroyForcibly);
    STARTED.clear();
  }

  /** Deletes the proptastic directory, as a build's clean does. */
  private static void clean() throws IOException {
    delete(build());
  }

  /** Deletes {@code root} and all under it, if it's there. */
  private static void delete(Path root) throws IOException {
    if (Files.exists(root)) {
      try (var paths = Files.walk(root)) {
        for (var path : paths.sorted(Comparator.reverseOrder()).toList()) {
          Files.delete(path);
        }
      }
    }
  }

  /** A worker process, and the lines it answers. */
  private record Worker(Process process, BufferedReader answers, Writer commands) {
    static Worker start(String... extra) throws IOException {
      var command = new ArrayList<String>();
      command.add(System.getProperty("worker.java"));
      command.add(
          "-javaagent:"
              + System.getProperty("worker.agent")
              + "=io/proptastic/targets/;points,coverage");
      command.addAll(List.of(extra));
      command.add("-cp");
      command.add(System.getProperty("java.class.path"));
      command.add("io.proptastic.fuzz.Worker");
      command.add("--dir=" + build());
      command.add("--input-limit=500");
      var builder =
          new ProcessBuilder(command)
              .directory(dir.toFile())
              .redirectError(ProcessBuilder.Redirect.DISCARD);
      // as fuzz starts its worker, whatever this build's own environment says
      builder.environment().put("PROPTASTIC_CORPUS_RECORD", "true");
      var process = builder.start();
      STARTED.add(process);
      return new Worker(
          process,
          new BufferedReader(
              new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8)),
          new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
    }

    void send(String... fields) throws IOException {
      commands.write(String.join("\t", fields) + "\n");
      commands.flush();
    }

    String next() throws IOException {
      var line = answers.readLine();
      assertThat(line).as("the worker answered").isNotNull();
      return line;
    }

    /** The next line that isn't PROGRESS, after checking every PROGRESS has six numbers. */
    String outcome() throws IOException {
      while (true) {
        var line = next();
        if (!line.startsWith("PROGRESS\t")) {
          return line;
        }
        assertThat(line.split("\t", -1)).hasSize(7);
      }
    }
  }

  private static String id(String method) {
    return PROPERTIES + "#" + method + "()";
  }

  private static String test(String method) {
    return PROPERTIES + "#" + method;
  }

  @Test
  void aSearchFindsWhatTheRandomTriesMissAndNamesItsCounterexample() throws Exception {
    var worker = Worker.start();
    assertThat(worker.next())
        .startsWith("READY\t")
        .contains("\t1\t")
        .endsWith("points,coverage\ttries");
    worker.send("FUZZ", id("aHeaderReads"), test("aHeaderReads"), "0x1", "30000");
    assertThat(worker.next()).startsWith("STARTED\t" + id("aHeaderReads") + "\t");
    // a PROGRESS just before FOUND, however soon it finds (decision 70)
    String before = null;
    var line = worker.next();
    while (line.startsWith("PROGRESS\t")) {
      assertThat(line.split("\t", -1)).hasSize(7);
      before = line;
      line = worker.next();
    }
    assertThat(before).isNotNull();
    var found = line.split("\t", -1);
    assertThat(found[0]).isEqualTo("FOUND");
    assertThat(found[2]).isEqualTo(before.split("\t", -1)[1]);
    assertThat(found[1]).matches("c[0-9a-f]{8}");
    worker.send("HALT");
    assertThat(worker.process().waitFor(30, TimeUnit.SECONDS)).isTrue();
    assertThat(worker.process().exitValue()).isZero();
  }

  @Test
  void aSearchThatFindsNothingSaysWhatItSearchedAndKeepsItsInputsThroughAClean() throws Exception {
    var worker = Worker.start();
    worker.next();
    worker.send("FUZZ", id("aHeaderHasCodes"), test("aHeaderHasCodes"), "0x2", "1500");
    worker.next();
    var searched = worker.outcome().split("\t", -1);
    assertThat(searched[0]).isEqualTo("SEARCHED");
    assertThat(searched).hasSize(6);
    assertThat(Long.parseLong(searched[1])).isPositive();
    worker.send("CORPUS", id("aHeaderHasCodes"));
    var entries = worker.next().split("\t", -1);
    assertThat(entries[0]).isEqualTo("ENTRIES");
    worker.commands().close();
    assertThat(worker.process().waitFor(30, TimeUnit.SECONDS)).isTrue();
    var kept = dir.resolve(".proptastic/fuzz").resolve(FileName.of(id("aHeaderHasCodes")));
    try (var files = Files.list(kept)) {
      assertThat(files.count()).isEqualTo(Long.parseLong(entries[1]));
    }
    clean();
    var next = Worker.start();
    next.next();
    next.send("CORPUS", id("aHeaderHasCodes"));
    assertThat(next.next()).startsWith("ENTRIES\t0\t");
    next.send("FUZZ", id("aHeaderHasCodes"), test("aHeaderHasCodes"), "0x2", "500");
    next.next();
    assertThat(next.outcome()).startsWith("SEARCHED\t");
    next.send("CORPUS", id("aHeaderHasCodes"));
    var startedFrom = next.next().split("\t", -1);
    assertThat(Long.parseLong(startedFrom[1])).isGreaterThanOrEqualTo(Long.parseLong(entries[1]));
  }

  /** A nightly's fresh machine restores the corpus and nothing else of the night before. */
  @Test
  void aFindGoesIntoTheCorpusWhichAloneTellsTheNextSearchItAlreadyFails() throws Exception {
    assertThat(search("aHeaderReads")).startsWith("FOUND\t");
    assertThat(event("aHeaderReads")).contains("\"fromCorpus\":false");
    assertThat(entries("aHeaderReads")).hasSize(1);
    clean();
    assertThat(search("aHeaderReads")).startsWith("FOUND\t");
    assertThat(event("aHeaderReads")).contains("\"fromCorpus\":true");
    assertThat(entries("aHeaderReads")).hasSize(1);
  }

  /** What a fix leaves behind: an entry that passes is kept, and the search goes on past it. */
  @Test
  void anEntryThatPassesNowIsKeptAndThePropertySearched() throws Exception {
    search("aHeaderReads");
    search("aHeaderHasCodes");
    var entry = entries("aHeaderReads").get(0);
    var fixed = corpus("aHeaderHasCodes").resolve(entry.getFileName());
    Files.copy(entry, fixed);
    clean();
    var searched = search("aHeaderHasCodes").split("\t", -1);
    assertThat(searched[0]).isEqualTo("SEARCHED");
    assertThat(Long.parseLong(searched[1])).isGreaterThan(1);
    assertThat(fixed).exists();
  }

  /** A fresh worker's search of {@code method}, at most a minute for a find: what it said. */
  private static String search(String method) throws Exception {
    var worker = Worker.start();
    worker.next();
    var millis = method.equals("aHeaderReads") ? "60000" : "500";
    worker.send("FUZZ", id(method), test(method), "0x1", millis);
    worker.next();
    var said = worker.outcome();
    worker.send("HALT");
    assertThat(worker.process().waitFor(30, TimeUnit.SECONDS)).isTrue();
    return said;
  }

  private static String event(String method) throws IOException {
    return Files.readString(build().resolve("events").resolve(FileName.of(id(method)) + ".json"));
  }

  private static Path corpus(String method) {
    return dir.resolve(".proptastic/corpus").resolve(FileName.of(id(method)));
  }

  /** The inputs in {@code method}'s corpus. */
  private static List<Path> entries(String method) throws IOException {
    try (var files = Files.list(corpus(method))) {
      return files.filter(file -> !file.endsWith("property.txt")).toList();
    }
  }

  @Test
  void aCountEndsASearchAtExactlyThatManyTriesAndASeedRepeatsIt() throws Exception {
    var first = searchedFor(5_000);
    assertThat(first).startsWith("SEARCHED\t5000\t");
    clean();
    delete(dir.resolve(".proptastic"));
    assertThat(searchedFor(5_000)).isEqualTo(first);
  }

  /** A fresh worker's search of 0x7 for {@code tries} tries and no time limit: what it said. */
  private static String searchedFor(long tries) throws Exception {
    var worker = Worker.start();
    worker.next();
    worker.send(
        "FUZZ", id("aHeaderHasCodes"), test("aHeaderHasCodes"), "0x7", "0", Long.toString(tries));
    worker.next();
    var searched = worker.outcome();
    worker.send("HALT");
    assertThat(worker.process().waitFor(30, TimeUnit.SECONDS)).isTrue();
    return searched;
  }

  @Test
  void stopEndsASearchEarly() throws Exception {
    var worker = Worker.start();
    worker.next();
    worker.send("FUZZ", id("aHeaderHasCodes"), test("aHeaderHasCodes"), "0x3", "600000");
    worker.next();
    worker.send("STOP");
    assertThat(worker.outcome()).startsWith("SEARCHED\t");
    worker.send("HALT");
  }

  @Test
  void aTestThatIsNoPropertyOrNoTestSaysSo() throws Exception {
    var worker = Worker.start();
    worker.next();
    worker.send("FUZZ", id("notAProperty"), test("notAProperty"), "0x4", "500");
    worker.next();
    assertThat(worker.outcome()).isEqualTo("NOT-A-PROPERTY\t" + test("notAProperty"));
    worker.send("FUZZ", id("noSuchTest"), test("noSuchTest"), "0x4", "500");
    worker.next();
    assertThat(worker.outcome()).startsWith("UNSTARTED\t");
    worker.send("BOGUS");
    assertThat(worker.next()).startsWith("ERROR\t");
    worker.send("HALT");
  }

  @Test
  void aFuzzSentOnTheLastSearchsEndIsTaken() throws Exception {
    var worker = Worker.start();
    worker.next();
    for (int round = 0; round < 500; round++) {
      worker.send("FUZZ", id("notAProperty"), test("notAProperty"), "0x6", "500");
      assertThat(worker.next()).as("round %d", round).startsWith("STARTED\t");
      assertThat(worker.outcome()).isEqualTo("NOT-A-PROPERTY\t" + test("notAProperty"));
    }
    worker.send("HALT");
    assertThat(worker.process().waitFor(30, TimeUnit.SECONDS)).isTrue();
  }

  @Test
  void anInputThatHangsIsWrittenAndTheWorkerEndsWithThree() throws Exception {
    var worker = Worker.start();
    worker.next();
    worker.send("FUZZ", id("aHeaderNeverHangs"), test("aHeaderNeverHangs"), "0x5", "60000");
    assertThat(worker.process().waitFor(60, TimeUnit.SECONDS)).isTrue();
    assertThat(worker.process().exitValue()).isEqualTo(3);
    try (var hangs = Files.list(build().resolve("fuzz"))) {
      assertThat(hangs.map(Path::getFileName).map(Path::toString))
          .anyMatch(name -> name.startsWith("hang-"));
    }
  }

  @Test
  void withoutTheAgentAddingCoverageTheWorkerIsNotReady() throws Exception {
    var command =
        List.of(
            System.getProperty("worker.java"),
            "-cp",
            System.getProperty("java.class.path"),
            "io.proptastic.fuzz.Worker");
    var process =
        new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
    STARTED.add(process);
    var line =
        new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))
            .readLine();
    assertThat(line).startsWith("NOT-READY\tno proptastic-agent");
    assertThat(process.waitFor(30, TimeUnit.SECONDS)).isTrue();
  }
}
