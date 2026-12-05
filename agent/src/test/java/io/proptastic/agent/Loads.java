package io.proptastic.agent;

import io.proptastic.board.GameBoard;

/**
 * Loads the named classes of {@code io.proptastic.board} in the order given, then plays a board to
 * its last rank: run in a JVM of its own per order, as which class loads first is what the agent's
 * rewriting of a package has to survive; then how many probes the agent added.
 */
public final class Loads {
  private Loads() {}

  public static void main(String[] names) throws ClassNotFoundException {
    for (var name : names) {
      Class.forName("io.proptastic.board." + name);
    }
    var board = GameBoard.of(true);
    while (board.move().row() < 7) {
      // to the last rank
    }
    System.out.println("moves " + board.moves());
    // how many probes the agent added, as it tells the library: none when it rewrote nothing
    System.out.println("probes " + System.getProperty("proptastic.probes", "none"));
  }
}
