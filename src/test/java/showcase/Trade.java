package showcase;

/** A trade, as the showcase's codec writes it. */
public record Trade(String symbol, long quantity, Side side) {
  public enum Side {
    BUY,
    SELL
  }
}
