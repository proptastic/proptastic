package desk;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.regex.Pattern;

/**
 * The Lean model's {@code reserve}, compiled by {@code lake build} and kept running: each
 * reservation is one JSON line to its stdin, its outcome one line back.
 */
final class LeanModel implements AutoCloseable {
  private static final Pattern ANSWER =
      Pattern.compile("\\{\"outcome\":\"(?<outcome>approved|rejected)\"(?:,\"reserved\":(?<reserved>\\d+))?}");

  /** The model's outcome: approved with the reservations after it, or rejected. */
  record Outcome(boolean approved, long reserved) {}

  private final Process process;
  private final BufferedWriter toModel;
  private final BufferedReader fromModel;
  int answers;
  long nanos;

  private LeanModel(Process process) {
    this.process = process;
    this.toModel =
        new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
    this.fromModel =
        new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
  }

  static LeanModel start(Path executable) {
    try {
      return new LeanModel(
          new ProcessBuilder(executable.toString()).redirectError(ProcessBuilder.Redirect.INHERIT).start());
    } catch (IOException e) {
      throw new UncheckedIOException("couldn't start the Lean model; run `lake build` in lean/", e);
    }
  }

  synchronized Outcome reserve(long position, long reserved, long quantity, long limit) {
    long start = System.nanoTime();
    try {
      toModel.write(
          "{\"position\":%d,\"reserved\":%d,\"quantity\":%d,\"limit\":%d}"
              .formatted(position, reserved, quantity, limit));
      toModel.newLine();
      toModel.flush();
      var line = fromModel.readLine();
      var answer = ANSWER.matcher(line == null ? "" : line);
      if (!answer.matches()) {
        throw new IllegalStateException("the Lean model said: " + line);
      }
      answers++;
      nanos += System.nanoTime() - start;
      return new Outcome(
          answer.group("outcome").equals("approved"),
          answer.group("reserved") == null ? reserved : Long.parseLong(answer.group("reserved")));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @Override
  public void close() {
    process.destroy();
  }
}
