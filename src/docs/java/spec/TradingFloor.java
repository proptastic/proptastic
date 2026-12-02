package spec;

import java.util.HashSet;
import java.util.Set;
import spec.ReservationDesk.Status;

/**
 * The desk and the world around it: the workers placing orders, the ones that die, and the clock.
 * A stateful test's steps are what this world does, so the desk needs no method for a crash.
 */
final class TradingFloor implements Reserve {
  private final ManualClock clock = new ManualClock();
  private final ReservationDesk desk;
  private final Set<String> abandoned = new HashSet<>();

  /** A floor around the desk {@code desks} opens on this floor's clock. */
  TradingFloor(Desks desks) {
    this.desk = desks.open(clock);
  }

  // snippet: trading-floor
  /** A worker places an order: the desk reserves it, or rejects it. */
  @Override
  public void reserve(String order) {
    desk.reserve(order);
  }

  /** The worker executes its order. */
  @Override
  public void execute(String order) {
    if (!abandoned.contains(order)) {
      desk.execute(order);
    }
  }

  /**
   * The worker holding an approved order dies: nothing calls the desk
   * for that order again.
   */
  @Override
  public void crash(String order) {
    if (desk.status(order) == Status.APPROVED) {
      abandoned.add(order);
    }
  }

  /** Time passes until a dead worker's lease has run out. */
  @Override
  public void expire(String order) {
    if (abandoned.contains(order) && desk.status(order) == Status.APPROVED) {
      clock.advance(ReservationDesk.LEASE);
    }
  }

  // end snippet

  ReservationDesk desk() {
    return desk;
  }

  /**
   * An order's status as the spec sees it: an approved order whose worker died is crashed, which
   * the desk can't know.
   */
  String status(String order) {
    var status = desk.status(order);
    return abandoned.contains(order) && status == Status.APPROVED ? "crashed" : status.label();
  }

  @Override
  public String toString() {
    return desk + (abandoned.isEmpty() ? "" : ", abandoned " + abandoned);
  }
}
