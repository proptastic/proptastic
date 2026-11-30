package domains;

// snippet: trade-record
record Trade(String symbol, Side side, int quantity, int priceInCents) {
  int valueInCents() {
    return quantity * priceInCents;
  }
}
// end snippet
