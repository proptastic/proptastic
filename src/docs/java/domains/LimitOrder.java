package domains;

// snippet: limit-order
record LimitOrder(
    String symbol, // what to buy
    int quantity, // how many shares
    int limitInCents) // the most it pays a share
    implements Order {
  @Override
  public String describe() {
    var shares = quantity + " " + symbol;
    return "buy " + shares + " at " + limitInCents + " cents or less";
  }
}
// end snippet
