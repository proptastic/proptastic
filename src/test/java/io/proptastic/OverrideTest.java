package io.proptastic;

import static io.proptastic.DomainsTest.always;
import static io.proptastic.DomainsTest.at;
import static io.proptastic.Proptastic.any;
import static io.proptastic.Proptastic.elements;
import static io.proptastic.Proptastic.integers;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

/** {@code any(…).with(Record::component, domain)}: a component given a domain of its own. */
class OverrideTest {
  record Trade(String symbol, int quantity, int priceInCents) {}

  record Line(String sku, int quantity) {}

  record Order(String customer, List<Line> lines) {}

  sealed interface Operation permits Deposit, Withdrawal {}

  record Deposit(String to, int amount) implements Operation {}

  record Withdrawal(String from, int amount) implements Operation {}

  @Test
  void aComponentIsDrawnFromItsOwnDomain() {
    var trades =
        any(Trade.class)
            .with(Trade::symbol, elements("AAPL", "MSFT"))
            .with(Trade::quantity, integers().atLeast(1).atMost(10));
    always(
        trades,
        trade ->
            List.of("AAPL", "MSFT").contains(trade.symbol())
                && trade.quantity() >= 1
                && trade.quantity() <= 10);
    assertEquals(new Trade("AAPL", 1, 0), at(trades));
  }

  @Test
  void anOverrideReachesItsRecordWhereverItIsDrawn() {
    var orders = any(Order.class).with(Line::quantity, integers().atLeast(1).atMost(5));
    always(
        orders,
        order ->
            order.lines().stream().allMatch(line -> line.quantity() >= 1 && line.quantity() <= 5));
    var operations =
        any(Operation.class)
            .with(Deposit::amount, integers().atLeast(1).atMost(100))
            .with(Withdrawal::amount, integers().atLeast(1).atMost(100));
    always(
        operations,
        operation ->
            operation instanceof Deposit deposit
                ? deposit.amount() >= 1 && deposit.amount() <= 100
                : ((Withdrawal) operation).amount() >= 1);
  }

  @Test
  void aComponentIsNamedByItsAccessorAndMustBeDrawn() {
    var lambda =
        assertThrows(
            IllegalArgumentException.class,
            () -> any(Trade.class).with((Trade trade) -> trade.quantity(), integers()));
    assertThat(lambda.getMessage())
        .startsWith("with() names a record's component by its accessor, such as Trade::quantity");
    var elsewhere =
        assertThrows(
            IllegalArgumentException.class,
            () -> any(Trade.class).with(Line::quantity, integers()));
    assertThat(elsewhere.getMessage())
        .isEqualTo(
            "Line::quantity is never drawn: io.proptastic.OverrideTest$Trade doesn't hold one");
  }
}
