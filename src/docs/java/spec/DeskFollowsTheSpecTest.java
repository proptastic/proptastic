package spec;

import static io.proptastic.Proptastic.elements;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.spec;
import static io.proptastic.Proptastic.steps;

import io.proptastic.Spec;
import io.proptastic.Steps;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class DeskFollowsTheSpecTest {
  // snippet: spec-trading
  /** The desk as spec Trading names its state: the position, the reservations, each order's. */
  static Spec<ReservationDesk> trading() {
    return spec(
        "Trading",
        Path.of("src/docs/tla/trading.dot"),
        desk ->
            Map.of(
                "position", desk.position(),
                "reserved", desk.reserved(),
                "status",
                    Map.of("A", status(desk, "A"), "B", status(desk, "B"), "C", status(desk, "C"))),
        desk -> true);
  }

  static Steps<ReservationDesk> theDesk(Supplier<ReservationDesk> desk) {
    return steps(desk)
        .step("reserve", elements("A", "B", "C"), ReservationDesk::reserve)
        .step("execute", elements("A", "B", "C"), ReservationDesk::execute)
        .step("crash", elements("A", "B", "C"), ReservationDesk::crash)
        .step("expire", elements("A", "B", "C"), ReservationDesk::expire);
  }

  // end snippet

  static String status(ReservationDesk desk, String order) {
    return desk.status(order).name().toLowerCase(Locale.ROOT);
  }

  @Test
  void theDeskFollowsTheSpec() {
    forAll(theDesk(() -> new ReservationDesk(80, 15, 100))).follows(trading());
  }

  // snippet: spec-race
  @Test
  @Tag("failing")
  void aCheckThenExecuteDeskDoesnt() {
    forAll(theDesk(() -> new RaceDesk(80, 15, 100))).follows(trading());
  }
  // end snippet
}
