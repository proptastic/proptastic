package spec;

import static io.proptastic.Proptastic.elements;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.spec;
import static io.proptastic.Proptastic.steps;

import io.proptastic.Spec;
import io.proptastic.Steps;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class DeskFollowsTheSpecTest {
  // snippet: spec-trading
  private static final List<String> ORDERS = List.of("A", "B", "C");

  /**
   * Spec Reserve, as TLC checked it with three orders: the floor's state
   * named as the spec names it.
   */
  static Spec<TradingFloor> reserveSpec() {
    return spec(
        "Reserve",
        Path.of("src/docs/tla/reserve.dot"),
        floor ->
            Map.of(
                "position", floor.desk().position(),
                "reserved", floor.desk().reserved(),
                "status", statuses(floor)),
        floor -> true);
  }

  /** Each order's status, as the spec spells it: {@code A :> "crashed"}. */
  static Map<String, String> statuses(TradingFloor floor) {
    var statuses = new LinkedHashMap<String, String>();
    for (var order : ORDERS) {
      statuses.put(order, floor.status(order));
    }
    return statuses;
  }

  /**
   * What the world does to a desk, on any of the three orders: each step
   * named for the spec's action it is.
   */
  static Steps<TradingFloor> theDesk(Desks desks) {
    var orders = elements(ORDERS);
    return steps(() -> new TradingFloor(desks))
        .step("reserve", orders, TradingFloor::reserve)
        .step("execute", orders, TradingFloor::execute)
        .step("crash", orders, TradingFloor::abandon)
        .step("expire", orders, TradingFloor::waitOutLease);
  }

  // end snippet

  // snippet: spec-follows
  @Test
  void theDeskFollowsTheSpec() {
    var steps = theDesk(clock -> new ReservationDesk(80, 15, 100, clock));
    forAll(steps).follows(reserveSpec());
  }

  // end snippet

  // snippet: spec-race
  @Test
  @Tag("failing")
  void aCheckThenExecuteDeskDoesnt() {
    var steps = theDesk(clock -> new RaceDesk(80, 15, 100, clock));
    forAll(steps).follows(reserveSpec());
  }
  // end snippet
}
