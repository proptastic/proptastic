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
import java.util.function.Supplier;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class DeskFollowsTheSpecTest {
  // snippet: spec-trading
  private static final List<String> ORDERS = List.of("A", "B", "C");

  /**
   * Spec Reserve, as TLC checked it with three orders: the desk's state
   * named as the spec names it.
   */
  static Spec<ReservationDesk> reserveSpec() {
    return spec(
        "Reserve",
        Path.of("src/docs/tla/reserve.dot"),
        desk ->
            Map.of(
                "position", desk.position(),
                "reserved", desk.reserved(),
                "status", statuses(desk)),
        desk -> true);
  }

  /** Each order's status, as the spec spells it: {@code A :> "approved"}. */
  static Map<String, String> statuses(ReservationDesk desk) {
    var statuses = new LinkedHashMap<String, String>();
    for (var order : ORDERS) {
      statuses.put(order, desk.status(order).label());
    }
    return statuses;
  }

  /** The desk's steps, on any of the three orders. */
  static Steps<ReservationDesk> theDesk(Supplier<ReservationDesk> desk) {
    var orders = elements(ORDERS);
    return steps(desk)
        .step("reserve", orders, ReservationDesk::reserve)
        .step("execute", orders, ReservationDesk::execute)
        .step("crash", orders, ReservationDesk::crash)
        .step("expire", orders, ReservationDesk::expire);
  }

  // end snippet

  // snippet: spec-follows
  @Test
  void theDeskFollowsTheSpec() {
    var steps = theDesk(() -> new ReservationDesk(80, 15, 100));
    forAll(steps).follows(reserveSpec());
  }

  // end snippet

  // snippet: spec-race
  @Test
  @Tag("failing")
  void aCheckThenExecuteDeskDoesnt() {
    forAll(theDesk(() -> new RaceDesk(80, 15, 100))).follows(reserveSpec());
  }
  // end snippet
}
