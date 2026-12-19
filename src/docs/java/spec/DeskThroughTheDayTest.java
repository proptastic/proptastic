package spec;

import static io.proptastic.Proptastic.elements;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.steps;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.Steps;
import io.proptastic.core.PropertyFailure;
import java.time.Duration;
import java.time.InstantSource;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * What the spec leaves out: the desk through a day of releases and slow fills, which the spec,
 * with one desk that fills at once, never takes.
 */
class DeskThroughTheDayTest {
  // snippet: trading-day-steps
  private static final List<String> ORDERS = List.of("A", "B", "C");

  /** The day's steps, on a desk a release opens as {@code reopens} does. */
  static Steps<TradingDay> theDay(TradingDay.Reopens reopens) {
    var orders = elements(ORDERS);
    return steps(() -> new TradingDay(reopens))
        .step("reserve", orders, TradingDay::reserve)
        .step("fill", orders, TradingDay::fill)
        .step("fill slowly", orders, TradingDay::fillSlowly)
        .step("a lease passes", TradingDay::aLeasePasses)
        .step("restart", TradingDay::restart)
        .invariant("counts every fill", TradingDay::countsEveryFill)
        .invariant("within the limit", TradingDay::withinTheLimit);
  }

  @Test
  void theDeskKeepsTheLimitThroughTheDay() {
    forAll(theDay(ReservationDesk::reopened)).seed(0x5eed).check();
  }

  // end snippet

  // snippet: trading-day-restarted
  @Test
  @Tag("failing")
  void aDeskRestartedAsNewDoesnt() {
    forAll(theDay(ReservationDesk::new)).seed(0x5eed).check();
  }

  // end snippet

  @Test
  void aDeskRestartedAsNewPassesTheLimit() {
    var failure =
        assertThrows(
            PropertyFailure.class, () -> forAll(theDay(ReservationDesk::new)).seed(0x5eed).check());
    assertThat(failure.getMessage()).startsWith("invariant \"within the limit\" broke");
  }

  /** The desk's old lease, 30 seconds, which a fill of 45 outlasts. */
  static final class ShortLeaseDesk extends ReservationDesk {
    ShortLeaseDesk(long start, InstantSource clock) {
      super(start, 15, 100, clock);
    }

    @Override
    protected Duration lease() {
      return Duration.ofSeconds(30);
    }
  }

  @Test
  void aLeaseTheSlowestFillOutlastsIsRefused() {
    var desk = new ShortLeaseDesk(80, new ManualClock());
    var refused = assertThrows(IllegalStateException.class, () -> desk.reserve("A"));
    assertThat(refused).hasMessage("a lease of PT30S doesn't outlast the slowest fill, PT45S");
  }

  @Test
  void theLeaseOutlastsTheSlowestFill() {
    assertThat(ReservationDesk.LEASE).isGreaterThan(ReservationDesk.SLOWEST_FILL);
  }

  /** A desk reopened takes no order for a lease, and counts the fills it didn't approve. */
  @Test
  void aReopenedDeskWaitsALeaseAndCountsFillsItDidntApprove() {
    var clock = new ManualClock();
    var desk = ReservationDesk.reopened(70, 15, 100, clock);
    desk.reserve("A");
    assertThat(desk.status("A")).isEqualTo(ReservationDesk.Status.REJECTED);
    desk.execute("B");
    assertThat(desk.position()).isEqualTo(85);
    clock.advance(ReservationDesk.LEASE);
    desk.reserve("C");
    assertThat(desk.status("C")).isEqualTo(ReservationDesk.Status.APPROVED);
  }

  /** A fill of an order the desk rejected, or already counted, isn't counted again. */
  @Test
  void aFillIsCountedOnce() {
    var desk = new ReservationDesk(85, 15, 100, new ManualClock());
    desk.reserve("A");
    desk.reserve("B");
    desk.execute("A");
    desk.execute("A");
    desk.execute("B");
    assertThat(desk.position()).isEqualTo(100);
  }
}
