package domains;

// snippet: order
/** An order to buy: at whatever the market asks, or at a limit or less. */
sealed interface Order permits MarketOrder, LimitOrder {
  String symbol();

  String describe();
}
// end snippet
