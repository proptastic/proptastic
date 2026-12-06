package domains;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.proptastic.Domain;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/guides/domains.mdx: the basic domains, then records, then oneOf. */
class DomainsTest {

  // ---- numbers

  // snippet: quantities-and-prices
  static Domain<Integer> quantities() {
    return integers().atLeast(1).atMost(10_000);
  }

  static Domain<Integer> pricesInCents() {
    return integers().greaterThan(0).lessThan(1_000_000);
  }

  // end snippet

  // snippet: two-lots
  @Test
  void aQuantitySplitsIntoTwoLots() {
    forAll(quantities())
        .check(
            quantity -> {
              int firstLot = quantity / 2;
              int secondLot = quantity - firstLot;

              assertEquals(quantity, firstLot + secondLot);
            });
  }

  // end snippet

  // ---- picking a value

  // snippet: symbols-and-sides
  static Domain<String> symbols() {
    return elements("AAPL", "MSFT", "NVDA");
  }

  static Domain<Side> sides() {
    return any(Side.class);
  }

  // end snippet

  // ---- strings

  // snippet: notes
  static Domain<String> notes() {
    return strings().ofLength(atMost(20));
  }

  // end snippet

  // snippet: alphabets
  static Domain<String> tickers() {
    return strings().from(UPPERCASE).ofLength(atLeast(1), atMost(5));
  }

  static Domain<String> orderIds() {
    return strings().from(UPPERCASE, DIGITS).ofLength(12);
  }

  // end snippet

  // snippet: non-blank
  static Domain<String> accountNames() {
    return strings().nonBlank().singleLine().ofLength(atMost(40));
  }

  // end snippet

  // snippet: names-are-never-blank
  @Test
  void anAccountNameStripsToSomething() {
    forAll(accountNames()).check(name -> assertThat(name.strip()).isNotEmpty());
  }

  // end snippet

  // ---- collections

  // snippet: collections
  static Domain<List<String>> baskets() {
    return lists(symbols()).ofSize(atLeast(1), atMost(5));
  }

  static Domain<Set<String>> watchlists() {
    return sets(symbols());
  }

  static Domain<Map<String, Integer>> holdings() {
    return maps(symbols(), quantities());
  }

  // end snippet

  // ---- map and filter

  // snippet: round-lots
  static Domain<Integer> roundLots() {
    return integers().atLeast(1).atMost(100).map(lots -> lots * 100);
  }

  static Domain<Integer> roundLotsByFilter() {
    return quantities().filter(quantity -> quantity % 100 == 0);
  }

  // end snippet

  // snippet: round-lot-property
  @Test
  void aRoundLotIsAWholeNumberOfHundreds() {
    forAll(roundLots()).check(quantity -> assertEquals(0, quantity % 100));
  }

  // end snippet

  // snippet: excluding-zero
  static Domain<Integer> divisors() {
    return integers().atLeast(-1_000).atMost(1_000).excluding(0);
  }

  @Test
  void dividingThenMultiplyingGivesTheNumberBack() {
    // Integer.MIN_VALUE / -1 overflows: leave it out
    forAll(integers().greaterThan(Integer.MIN_VALUE), divisors())
        .check(
            (number, divisor) -> {
              var back = number / divisor * divisor + number % divisor;
              assertEquals(number, back);
            });
  }

  // end snippet

  /** Every domain the page defines draws, inside its bounds, though the page shows no property. */
  @Test
  void everyDomainOnThePageDraws() {
    forAll(pricesInCents(), notes(), baskets(), watchlists(), holdings(), roundLotsByFilter())
        .allow("filter", "the page shows roundLotsByFilter() as the way not to draw them")
        .check(
            (priceInCents, note, basket, watchlist, holding, roundLot) -> {
              assertThat(priceInCents).isBetween(1, 999_999);
              assertThat(note.codePointCount(0, note.length())).isLessThanOrEqualTo(20);
              assertThat(basket).hasSizeBetween(1, 5);
              assertThat(watchlist).isSubsetOf("AAPL", "MSFT", "NVDA");
              assertThat(holding.values())
                  .allSatisfy(quantity -> assertThat(quantity).isPositive());
              assertEquals(0, roundLot % 100);
            });
  }

  // ---- records

  // snippet: trades
  static Domain<Trade> trades() {
    return domain(symbols(), sides(), quantities(), pricesInCents(), Trade::new);
  }

  // end snippet

  @Tag("failing")
  // snippet: trade-value
  @Test
  void aTradesValueIsItsQuantityTimesItsPrice() {
    forAll(trades())
        .check(
            trade -> {
              long expected = (long) trade.quantity() * trade.priceInCents();

              assertEquals(expected, trade.valueInCents());
            });
  }

  // end snippet

  // snippet: trades-by-name
  static Domain<Trade> tradesByName() {
    return domain(
        source ->
            new Trade(
                source.draw(symbols()),
                source.draw(sides()),
                source.draw(quantities()),
                source.draw(pricesInCents())));
  }

  // end snippet

  @Test
  void bothFormsDrawTrades() {
    forAll(tradesByName(), trades())
        .check(
            (byName, combined) -> {
              assertThat(byName.quantity()).isBetween(1, 10_000);
              assertThat(combined.quantity()).isBetween(1, 10_000);
            });
  }

  // ---- one of several

  // snippet: any-trades
  static Domain<Trade> anyTrades() {
    return any(Trade.class)
        .with(Trade::symbol, symbols())
        .with(Trade::quantity, quantities())
        .with(Trade::priceInCents, pricesInCents());
  }

  // end snippet

  @Test
  void anyTradeKeepsToItsComponentsDomains() {
    forAll(anyTrades())
        .check(
            trade -> {
              assertThat(trade.symbol()).isIn("AAPL", "MSFT", "NVDA");
              assertThat(trade.quantity()).isBetween(1, 10_000);
              assertThat(trade.priceInCents()).isBetween(1, 999_999);
            });
  }

  // snippet: any-order
  @Test
  void anyOrderNamesItsSymbol() {
    forAll(any(Order.class))
        .check(
            order -> {
              var description = order.describe();
              assertThat(description).contains(order.symbol());
            });
  }

  // end snippet

  // snippet: orders
  static Domain<Order> orders() {
    return oneOf(marketOrders(), limitOrders());
  }

  static Domain<MarketOrder> marketOrders() {
    return domain(symbols(), quantities(), MarketOrder::new);
  }

  static Domain<LimitOrder> limitOrders() {
    return domain(symbols(), quantities(), pricesInCents(), LimitOrder::new);
  }

  // end snippet

  // snippet: order-property
  @Test
  void anOrderNamesItsSymbol() {
    forAll(orders())
        .check(
            order -> {
              var description = order.describe();
              assertThat(description).contains(order.symbol());
            });
  }

  // end snippet
}
