package spec;

import static io.proptastic.Proptastic.elements;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.spec;
import static io.proptastic.Proptastic.steps;
import static java.util.stream.Collectors.toMap;

import io.proptastic.Spec;
import io.proptastic.Steps;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class DeskFollowsTheSpecTest {
  // snippet: spec-trading
  private static final List<String> ORDERS = List.of("A", "B", "C");

  /**
   * Spec Trading, as TLC checked it with three orders: the desk's state named as the spec names it.
   */
  static Spec<ReservationDesk> trading() {
    return spec(
        "Trading",
        Path.of("src/docs/tla/trading.dot"),
        desk ->
            Map.of(
                "position", desk.position(),
                "reserved", desk.reserved(),
                "status",
                    ORDERS.stream()
                        .collect(toMap(Function.identity(), order -> desk.status(order).label()))),
        desk -> true);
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
    forAll(theDesk(() -> new ReservationDesk(80, 15, 100))).follows(trading());
  }

  // end snippet

  // snippet: spec-race
  @Test
  @Tag("failing")
  void aCheckThenExecuteDeskDoesnt() {
    forAll(theDesk(() -> new RaceDesk(80, 15, 100))).follows(trading());
  }
  // end snippet
}
