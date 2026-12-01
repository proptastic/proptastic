package desk;

/** The limit itself is refused: {@code <} where the calculation says {@code <=}. */
final class OffByOneDesk extends ReservationDesk {
  OffByOneDesk(long start, long quantity, long limit) {
    super(start, quantity, limit);
  }

  @Override
  public boolean canExecute(long held, long amount) {
    return held + amount < limit();
  }
}
