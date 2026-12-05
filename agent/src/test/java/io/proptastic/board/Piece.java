package io.proptastic.board;

/**
 * A sealed interface whose own static code makes either of its classes, so a rewriter that works
 * out the type both share has to know {@code King} and {@code Pawn} while {@code Piece} itself is
 * still being loaded.
 */
public sealed interface Piece permits King, Pawn {
  /** What a pawn on the last rank becomes: a king here, to keep the fixture small. */
  static Piece promoted(boolean lastRank) {
    return lastRank ? new King() : new Pawn(Pawn.opening);
  }

  /** How far it moves in one turn. */
  int reach();
}
