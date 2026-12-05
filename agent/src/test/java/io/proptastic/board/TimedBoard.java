package io.proptastic.board;

/** A subclass of a class whose code makes it. */
public final class TimedBoard extends GameBoard {
  private long ticks;

  @Override
  public Square move() {
    ticks++;
    return super.move();
  }

  /** How long it has run, in moves. */
  public long ticks() {
    return ticks;
  }
}
