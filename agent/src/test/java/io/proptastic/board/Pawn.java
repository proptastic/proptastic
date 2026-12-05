package io.proptastic.board;

/** A record of a sealed interface. */
public record Pawn(int steps) implements Piece {
  /** How far a new pawn moves: a field read, so a switch point, in {@code Piece}'s own code. */
  static int opening = 1;

  @Override
  public int reach() {
    return steps;
  }
}
