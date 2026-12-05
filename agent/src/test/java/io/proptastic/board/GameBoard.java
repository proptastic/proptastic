package io.proptastic.board;

/**
 * A class whose own static code makes it or its subclass, so working out the type both share needs
 * {@code TimedBoard}, which can't load until {@code GameBoard} has: the shape a real board took
 * when the agent rewrote its package.
 */
public class GameBoard {
  static final int SIZE = 8;

  private static int made;

  private Piece piece = new Pawn(1);
  private Square square = new Square(0, 0);
  private int moves;

  /** A board, timed or not. */
  public static GameBoard of(boolean timed) {
    made++;
    return timed ? new TimedBoard() : new GameBoard();
  }

  /** How many boards have been made. */
  public static int made() {
    return made;
  }

  /** Moves the piece as far as it reaches, promoting it on the last rank. */
  public Square move() {
    square = square.ahead(piece.reach());
    piece = Piece.promoted(square.row() == SIZE - 1);
    moves++;
    return square;
  }

  /** How many moves the board has made. */
  public int moves() {
    return moves;
  }
}
