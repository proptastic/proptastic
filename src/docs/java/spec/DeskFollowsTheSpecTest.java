package spec;

import static io.proptastic.Proptastic.elements;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.spec;
import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.Spec;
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

  /** What the world does to a desk: the spec's actions, on any order. */
  static ReserveSteps<TradingFloor> theDesk(Desks desks) {
    var orders = elements(ORDERS);
    return ReserveSteps.steps(() -> new TradingFloor(desks))
        .reserve(orders)
        .execute(orders)
        .crash(orders)
        .expire(orders)
        .when(TradingFloor::noLiveLease);
  }

  // end snippet

  // snippet: spec-follows
  @Test
  void theDeskFollowsTheSpec() {
    var steps = theDesk(clock -> new ReservationDesk(80, 15, 100, clock));
    forAll(steps).seed(0x5eed).follows(reserveSpec());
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

  /**
   * With room for two approved orders, which the docs' constants never give, time passing for a
   * dead worker's lease would expire a live one's too, a step the spec's Expire(o) doesn't allow;
   * found by following the spec by TLC traces at larger constants. So time passes only once no live
   * worker holds a lease.
   */
  @Test
  void timePassesOnlyOnceNoLiveWorkerHoldsALease() {
    var floor = new TradingFloor(clock -> new ReservationDesk(0, 15, 1_000, clock));
    floor.reserve("A");
    floor.reserve("B");
    floor.crash("A");
    assertThat(floor.noLiveLease()).isFalse();
    floor.execute("B");
    assertThat(floor.noLiveLease()).isTrue();
    floor.expire("A");
    assertThat(statuses(floor)).containsEntry("A", "expired").containsEntry("B", "done");
  }
}
