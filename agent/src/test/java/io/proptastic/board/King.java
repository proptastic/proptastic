package io.proptastic.board;

/** A class of a sealed interface. */
public final class King implements Piece {
  @Override
  public int reach() {
    return 1;
  }
}
