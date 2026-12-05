package io.proptastic.agent;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The agent rewriting a whole package, {@code io.proptastic.board}: interfaces, records, a sealed
 * hierarchy and classes whose code makes their own subclasses, each order of loading in a JVM of
 * its own. Every class loads, is rewritten, and runs, whichever comes first.
 */
class LoadingTest {
  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "GameBoard",
        "TimedBoard",
        "Piece",
        "King Pawn Piece",
        "Pawn",
        "Square GameBoard",
        "TimedBoard Piece GameBoard",
      })
  void aPackageLoadsInAnyOrder(String order) throws IOException, InterruptedException {
    var names = order.isEmpty() ? List.<String>of() : List.of(order.split(" "));
    for (var modes : List.of("points", "points,coverage")) {
      var run = run(modes, names);
      assertThat(run.errors()).as(modes).isEmpty();
      assertThat(run.output()).as(modes).isEqualTo("moves 7\n");
      assertThat(run.exit()).as(modes).isZero();
    }
  }

  /** What a JVM printed and how it ended. */
  private record Run(String output, String errors, int exit) {}

  private static Run run(String modes, List<String> order)
      throws IOException, InterruptedException {
    var command = new ArrayList<String>();
    command.add(ProcessHandle.current().info().command().orElseThrow());
    command.add("-javaagent:" + System.getProperty("agent.jar") + "=io/proptastic/board/;" + modes);
    command.add("-cp");
    command.add(System.getProperty("java.class.path"));
    command.add(Loads.class.getName());
    command.addAll(order);
    var process = new ProcessBuilder(command).start();
    var output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    var errors = new String(process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
    assertThat(process.waitFor(1, TimeUnit.MINUTES)).isTrue();
    return new Run(output, errors, process.exitValue());
  }
}
