package io.proptastic.agent;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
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
    var points = run(BOARD + ";points", names);
    assertThat(points.errors()).isEmpty();
    assertThat(points.output()).isEqualTo("moves 7\nprobes 0\n");
    assertThat(points.exit()).isZero();
    var coverage = run(BOARD + ";points,coverage", names);
    assertThat(coverage.errors()).isEmpty();
    assertThat(coverage.output()).isEqualTo("moves 7\nprobes " + probes(BOARD) + "\n");
    assertThat(coverage.exit()).isZero();
  }

  private static final String BOARD = "io/proptastic/board/";

  /**
   * A class named alone is rewritten, and its package's other classes aren't: fewer probes than the
   * package's, and more than none.
   */
  @Test
  void aClassNamedAloneIsRewrittenAlone() throws IOException, InterruptedException {
    var board = run(BOARD + "GameBoard;coverage", List.of());
    assertThat(board.errors()).isEmpty();
    long probes = probes(BOARD + "GameBoard");
    assertThat(probes).isPositive().isLessThan(probes(BOARD));
    assertThat(board.output()).isEqualTo("moves 7\nprobes " + probes + "\n");
    assertThat(run(BOARD + "TimedBoard;points", List.of()).output())
        .isEqualTo("moves 7\nprobes 0\n");
  }

  /** A name no class that loaded matched is said once as the JVM ends, and nothing is rewritten. */
  @Test
  void aNameThatMatchesNothingIsSaid() throws IOException, InterruptedException {
    var rook = run(BOARD + "Rook,io/proptastic/rooks/;coverage", List.of());
    assertThat(rook.output()).isEqualTo("moves 7\nprobes none\n");
    assertThat(rook.errors())
        .isEqualTo(Seen.said(BOARD + "Rook") + "\n" + Seen.said("io/proptastic/rooks/") + "\n");
  }

  /** How many probes the agent added rewriting {@code names} for coverage, all of the board run. */
  private static long probes(String names) throws IOException, InterruptedException {
    var said = run(names + ";coverage", List.of()).output();
    return Long.parseLong(said.substring(said.indexOf("probes ") + 7).strip());
  }

  /** What a JVM printed and how it ended. */
  private record Run(String output, String errors, int exit) {}

  private static Run run(String scope, List<String> order)
      throws IOException, InterruptedException {
    var command = new ArrayList<String>();
    command.add(ProcessHandle.current().info().command().orElseThrow());
    command.add("-javaagent:" + System.getProperty("agent.jar") + "=" + scope);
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
