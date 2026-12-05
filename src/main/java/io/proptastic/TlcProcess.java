package io.proptastic;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * TLC run once, in a JVM of its own, on modules proptastic wrote into a directory of their own that
 * extend a spec in {@code library}: what it printed. One worker, so the same modules print the
 * same, and the directory is deleted after.
 */
final class TlcProcess {
  private TlcProcess() {}

  /** The modules to write, by name: each one's {@code .tla}, and the config of the one checked. */
  record Job(String module, Map<String, String> modules, String config) {}

  /**
   * What TLC printed checking {@code job} with the jar {@code tlc}, finding the spec in {@code
   * library}; throws if it printed nothing in {@code seconds}.
   */
  static String run(String tlc, Path library, Job job, long seconds)
      throws IOException, InterruptedException {
    var work = Files.createTempDirectory("proptastic-tlc");
    try {
      for (var module : job.modules().entrySet()) {
        Files.writeString(work.resolve(module.getKey() + ".tla"), module.getValue());
      }
      Files.writeString(work.resolve(job.module() + ".cfg"), job.config());
      return printed(command(tlc, library, work, job.module()), work, seconds);
    } finally {
      deleted(work);
    }
  }

  private static String printed(List<String> command, Path work, long seconds)
      throws IOException, InterruptedException {
    var printed = work.resolve("tlc.out");
    var process =
        new ProcessBuilder(command)
            .directory(work.toFile())
            .redirectErrorStream(true)
            .redirectOutput(printed.toFile())
            .start();
    if (!process.waitFor(seconds, TimeUnit.SECONDS)) {
      process.destroyForcibly();
      throw new IllegalStateException("nothing in " + seconds + "s");
    }
    return Files.readString(printed, StandardCharsets.UTF_8);
  }

  /** TLC on {@code module}, with this build's Java, finding the spec in {@code library}. */
  private static List<String> command(String tlc, Path library, Path work, String module) {
    var java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    return List.of(
        java,
        "-XX:+UseParallelGC",
        "-DTLA-Library=" + library,
        "-cp",
        tlc,
        "tlc2.TLC",
        "-deadlock",
        "-workers",
        "1",
        "-metadir",
        work.resolve("states").toString(),
        "-config",
        module + ".cfg",
        module);
  }

  /**
   * TLC's first word on what went wrong, or {@code otherwise}: for a module that doesn't parse, the
   * first error the parser gave.
   */
  static String error(String output, String otherwise) {
    var parsed = output.indexOf("*** Errors:");
    if (parsed >= 0) {
      return output
          .substring(parsed)
          .lines()
          .skip(1)
          .map(String::strip)
          .filter(line -> !line.isEmpty())
          .limit(2)
          .collect(java.util.stream.Collectors.joining(": "));
    }
    return output
        .lines()
        .map(String::strip)
        .filter(line -> !line.isEmpty())
        .filter(TlcProcess::wrong)
        .findFirst()
        .orElse(otherwise);
  }

  private static boolean wrong(String line) {
    return line.startsWith("Error") || line.startsWith("Unknown") || line.startsWith("Attempted");
  }

  private static void deleted(Path work) throws IOException {
    try (var paths = Files.walk(work)) {
      for (var path : paths.sorted(Comparator.reverseOrder()).toList()) {
        Files.deleteIfExists(path);
      }
    }
  }
}
