package io.proptastic.commands;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * A worker running, spoken to over protocol 1: {@code READY} or {@code NOT-READY} first; then for
 * each {@code FUZZ} a {@code STARTED}, a {@code PROGRESS} about each second, and one of {@code
 * FOUND}, {@code SEARCHED}, {@code NOT-A-PROPERTY}, {@code UNSTARTED} or {@code ERROR}; {@code
 * STOP} ends a search early, and {@code HALT} the worker. A worker that ends with 3 left the input
 * that hung in {@code fuzz/hang-<hash>}. Its stderr, the tests' own output, goes to {@code
 * fuzz/worker.log} in proptastic's directory.
 */
final class Worker {
  /** How long a worker may take to say it's ready. */
  static final Duration STARTING = Duration.ofMinutes(2);

  private final Process process;
  private final Writer stdin;

  /** Each line the worker said, then none once its stdout ends. */
  private final BlockingQueue<Optional<String>> lines = new LinkedBlockingQueue<>();

  private boolean ended;

  /** Which group's worker this is. */
  final int group;

  /** proptastic's directory it was given, where it writes a hang's input. */
  final Path files;

  /** Whether its {@code READY} ends with {@code tries}: it takes {@code FUZZ}'s sixth field. */
  private boolean takesTries;

  private Worker(Process process, int group, Path files) {
    this.process = process;
    this.stdin = new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8);
    this.group = group;
    this.files = files;
    var reader = new Thread(this::read, "proptastic-fuzz-worker-" + group);
    reader.setDaemon(true);
    reader.start();
  }

  /** Starts {@code group}'s worker, and reads its first line: {@code READY}, else why not. */
  static Worker start(Guided.Group group, int index) {
    var log = group.module().files().resolve("fuzz");
    Process process;
    try {
      Files.createDirectories(log);
      var builder =
          new ProcessBuilder(group.command())
              .directory(group.module().dir().toFile())
              .redirectError(ProcessBuilder.Redirect.appendTo(log.resolve("worker.log").toFile()));
      builder.environment().put("PROPTASTIC_COMMANDS", group.commands());
      process = builder.start();
    } catch (IOException e) {
      throw new Guided.NotReady("the worker couldn't start: " + e.getMessage());
    }
    var worker = new Worker(process, index, group.module().files());
    var first = worker.next(STARTING);
    if (first.filter(line -> line.startsWith("READY\t")).isPresent()) {
      var fields = List.of(first.get().split("\t", -1));
      worker.takesTries = fields.size() > 5 && fields.subList(5, fields.size()).contains("tries");
      return worker;
    }
    worker.halt();
    throw new Guided.NotReady(first.map(Worker::notReady).orElse(silent(log)));
  }

  private static String notReady(String line) {
    return line.startsWith("NOT-READY\t")
        ? line.substring("NOT-READY\t".length())
        : "the worker said " + line;
  }

  private static String silent(Path log) {
    return "the worker said nothing within "
        + STARTING.toSeconds()
        + "s; its log is "
        + log.resolve("worker.log");
  }

  private void read() {
    try (var reader =
        new BufferedReader(
            new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
      for (var line = reader.readLine(); line != null; line = reader.readLine()) {
        lines.add(Optional.of(line));
      }
    } catch (IOException e) {
      // the worker's gone: said as its end
    }
    lines.add(Optional.empty());
  }

  /**
   * The next line within {@code wait}: none when there's none yet, or when the worker has ended,
   * which {@link #ended()} then says.
   */
  Optional<String> next(Duration wait) {
    if (ended) {
      return Optional.empty();
    }
    Optional<String> line;
    try {
      line = lines.poll(wait.toMillis(), TimeUnit.MILLISECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return Optional.empty();
    }
    if (line == null) {
      return Optional.empty();
    }
    ended = line.isEmpty();
    return line;
  }

  /**
   * Whether it takes a count of tries, {@code FUZZ}'s sixth field, and a {@code <millis>} of 0 as
   * no time limit (decision 169).
   */
  boolean takesTries() {
    return takesTries;
  }

  /** Whether the worker's stdout has ended. */
  boolean ended() {
    return ended;
  }

  /** Sends one command, its fields tab-separated: whether it went. */
  boolean send(String... fields) {
    try {
      stdin.write(String.join("\t", fields) + "\n");
      stdin.flush();
      return true;
    } catch (IOException e) {
      return false;
    }
  }

  /** How the worker exited, once it has. */
  Optional<Integer> exit() {
    try {
      return Optional.of(process.waitFor());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return Optional.empty();
    }
  }

  /** Ends the worker: {@code HALT}, then its exit. */
  void halt() {
    send("HALT");
    try {
      stdin.close();
    } catch (IOException e) {
      // already gone
    }
    try {
      if (!process.waitFor(10, TimeUnit.SECONDS)) {
        process.destroyForcibly();
      }
    } catch (InterruptedException e) {
      process.destroyForcibly();
      Thread.currentThread().interrupt();
    }
  }
}
