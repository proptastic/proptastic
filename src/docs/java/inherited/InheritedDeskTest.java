package inherited;

import static io.proptastic.Proptastic.elements;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.spec;
import static io.proptastic.Proptastic.steps;

import inherited.TradingDesk.Status;
import io.proptastic.Spec;
import io.proptastic.Steps;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class InheritedDeskTest {
  private static final List<String> ORDERS = List.of("A", "B", "C");

  /** Each order's status, as the spec spells it: {@code A :> "approved"}. */
  static Map<String, String> statuses(TradingDesk desk) {
    var statuses = new LinkedHashMap<String, String>();
    for (var order : ORDERS) {
      statuses.put(order, desk.status(order).label());
    }
    return statuses;
  }

  // snippet: inherited-follows
  /** The spec backed out of the desk: what the code does, not what it should. */
  static Spec<TradingDesk> checkThenExecute() {
    return spec(
        "CheckThenExecute",
        Path.of("src/docs/tla/check-then-execute.dot"),
        desk -> Map.of("position", desk.position(), "status", statuses(desk)),
        desk -> true);
  }

  /** The desk's steps, named as the spec names them, on any of three orders. */
  static Steps<TradingDesk> theInheritedDesk() {
    var orders = elements(ORDERS);
    return steps(() -> new TradingDesk(80, 15, 100))
        .step("check", orders, TradingDesk::check)
        .step("execute", orders, TradingDesk::execute);
  }

  @Test
  void theDeskFollowsTheSpecBackedOutOfIt() {
    forAll(theInheritedDesk()).follows(checkThenExecute());
  }

  // end snippet

  // snippet: inherited-reserve
  /**
   * What spec Reserve calls reserved: 15 for each approved order not yet
   * executed. The inherited desk keeps no such number, but it holds the
   * capacity all the same.
   */
  static long reserved(TradingDesk desk) {
    var statuses = ORDERS.stream().map(desk::status);
    return 15 * statuses.filter(Status.APPROVED::equals).count();
  }

  /** Spec Reserve, the intended design, with the inherited desk's state. */
  static Spec<TradingDesk> reserveSpec() {
    return spec(
        "Reserve",
        Path.of("src/docs/tla/reserve.dot"),
        desk ->
            Map.of(
                "position", desk.position(),
                "reserved", reserved(desk),
                "status", statuses(desk)),
        desk -> true);
  }

  /** The inherited desk's check is where the design reserves. */
  static Steps<TradingDesk> asTheDesignNamesIt() {
    var orders = elements(ORDERS);
    return steps(() -> new TradingDesk(80, 15, 100))
        .step("reserve", orders, TradingDesk::check)
        .step("execute", orders, TradingDesk::execute);
  }

  @Test
  @Tag("failing")
  void theInheritedDeskDoesntFollowTheDesign() {
    forAll(asTheDesignNamesIt()).follows(reserveSpec());
  }
  // end snippet
}
