package domains;

// snippet: market-order
record MarketOrder(String symbol, int quantity) implements Order {
  @Override
  public String describe() {
    return "buy %d %s at market".formatted(quantity, symbol);
  }
}
// end snippet
