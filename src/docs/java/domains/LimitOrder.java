package domains;

// snippet: limit-order
record LimitOrder(String symbol, int quantity, int limitInCents) implements Order {
  @Override
  public String describe() {
    return "buy %d %s at %d cents or less".formatted(quantity, symbol, limitInCents);
  }
}
// end snippet
