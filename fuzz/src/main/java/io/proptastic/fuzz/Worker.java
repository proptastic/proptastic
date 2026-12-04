package io.proptastic.fuzz;

import io.proptastic.Fuzzing;
import io.proptastic.core.Settings;
import java.io.BufferedReader;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;

/**
 * Fuzz's worker (decision 70): searches a project's properties for the CLI. It speaks protocol 1,
 * mutastic's line protocol: one command a line on stdin, its fields tab-separated, answers on
 * stdout, and the tests' own output on stderr, so a test that prints can't break a line. It halts
 * when stdin closes.
 *
 * <p>Arguments: {@code --dir=<dir>}, where proptastic keeps its files (the library's own default
 * otherwise), though what a search keeps goes beside the corpus ({@link Kept}), and {@code
 * --input-limit=<millis>}, how long one input may run before it's a hang (1 second).
 *
 * <table>
 *   <caption>Protocol 1</caption>
 *   <tr><th>The CLI sends</th><th>The worker answers</th></tr>
 *   <tr><td>(on start)</td><td>{@code READY <version> 1 <jdk> <agent modes>}, or {@code NOT-READY
 *       <why>}</td></tr>
 *   <tr><td>{@code FUZZ <property id> <test> <seed> <millis>}</td><td>{@code STARTED <property id>
 *       <probes loaded>}, {@code PROGRESS} each second, then one of {@code FOUND}, {@code
 *       SEARCHED}, {@code NOT-A-PROPERTY}, {@code UNSTARTED} or {@code ERROR}</td></tr>
 *   <tr><td>{@code STOP}</td><td>the running search's {@code SEARCHED}, early</td></tr>
 *   <tr><td>{@code CORPUS <property id>}</td><td>{@code ENTRIES <kept> <features>}</td></tr>
 *   <tr><td>{@code HALT}, or stdin closing</td><td>nothing; the worker exits 0</td></tr>
 * </table>
 */
public final class Worker {
  private static final long INPUT_LIMIT_MILLIS = 1_000;

  private final Protocol protocol;
  private final Search search;
  private final ExecutorService runner = Executors.newSingleThreadExecutor();
  private @Nullable Future<?> running;

  private Worker(Protocol protocol) {
    this.protocol = protocol;
    this.search = new Search(protocol, new Kept(Kept.BY_DEFAULT, Settings.fuzzKeep()));
  }

  public static void main(String[] arguments) throws IOException, InterruptedException {
    var protocol =
        new Protocol(
            new PrintStream(
                new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8));
    // the tests' output goes where the protocol doesn't
    System.setOut(System.err);
    var ready = Readiness.of(version());
    protocol.say(ready.line());
    if (!ready.ready()) {
      return;
    }
    var dir = option(arguments, "--dir=", System.getProperty("proptastic.dir", "build/proptastic"));
    // the library's store and corpus, and the watchdog's files, all where the CLI said
    System.setProperty("proptastic.dir", dir);
    Watchdog.start(Path.of(dir), inputLimit(arguments));
    var worker = new Worker(protocol);
    worker.serve(new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)));
  }

  private void serve(BufferedReader in) throws IOException, InterruptedException {
    for (var line = in.readLine(); line != null; line = in.readLine()) {
      var fields = line.split("\t", -1);
      if (fields[0].equals("HALT")) {
        break;
      }
      command(fields);
    }
    Fuzzing.stop();
    runner.shutdown();
    runner.awaitTermination(1, TimeUnit.MINUTES);
  }

  private void command(String[] fields) {
    switch (fields[0]) {
      case "FUZZ" -> fuzz(fields);
      case "STOP" -> Fuzzing.stop();
      case "CORPUS" -> {
        if (fields.length == 2) {
          search.corpus(fields[1]);
        } else {
          protocol.say("ERROR", "CORPUS takes a property id");
        }
      }
      default -> protocol.say("ERROR", "no command " + fields[0]);
    }
  }

  /** {@code FUZZ <property id> <test> <seed> <millis>}, run while the worker reads on. */
  private void fuzz(String[] fields) {
    if (running != null && !running.isDone()) {
      protocol.say("ERROR", "a search is already running: send STOP, then FUZZ");
      return;
    }
    if (fields.length != 5) {
      protocol.say("ERROR", "FUZZ takes a property id, a test, a seed and millis");
      return;
    }
    try {
      long seed = Long.parseUnsignedLong(fields[3].replaceFirst("^0x", ""), 16);
      long millis = Long.parseLong(fields[4]);
      running = runner.submit(() -> fuzz(fields[1], fields[2], seed, millis));
    } catch (NumberFormatException notANumber) {
      protocol.say("ERROR", "FUZZ's seed is 0x and hex digits, its millis a number");
    }
  }

  /** A search, whose every way of ending is a line: one that throws says what it threw. */
  private void fuzz(String property, String test, long seed, long millis) {
    try {
      search.fuzz(property, test, seed, millis);
    } catch (RuntimeException | LinkageError broken) {
      broken.printStackTrace();
      protocol.say("ERROR", "the search broke: " + broken);
    }
  }

  private static long inputLimit(String[] arguments) {
    return Long.parseLong(option(arguments, "--input-limit=", Long.toString(INPUT_LIMIT_MILLIS)));
  }

  private static String option(String[] arguments, String prefix, String otherwise) {
    for (var argument : arguments) {
      if (argument.startsWith(prefix)) {
        return argument.substring(prefix.length());
      }
    }
    return otherwise;
  }

  private static String version() {
    var said = Worker.class.getPackage().getImplementationVersion();
    return said == null ? "dev" : said;
  }
}
