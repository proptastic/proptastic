package io.proptastic.commands;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

/** A tool the plugins run for a model, TLC or Lake: what it printed, and its exit. */
final class Processes {
  private Processes() {}

  /** What a process printed, its output and errors together, and its exit. */
  record Printed(int exit, String output) {}

  /** Runs {@code command} in {@code directory} to its end. */
  static Printed run(List<String> command, Path directory) throws IOException {
    var process =
        new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).start();
    try (var out = process.getInputStream()) {
      var output = new String(out.readAllBytes(), StandardCharsets.UTF_8);
      return new Printed(process.waitFor(), output);
    } catch (InterruptedException interrupted) {
      process.destroy();
      Thread.currentThread().interrupt();
      throw new IOException(command.get(0) + " was interrupted", interrupted);
    }
  }
}
