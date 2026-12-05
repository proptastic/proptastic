package io.proptastic.board;

/** A record the board refers to before either is loaded. */
public record Square(int row, int column) {
  /** The square {@code reach} rows on, or this one at the board's edge. */
  public Square ahead(int reach) {
    return row + reach < GameBoard.SIZE ? new Square(row + reach, column) : this;
  }
}
