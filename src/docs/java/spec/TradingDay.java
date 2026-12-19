package spec;

import static io.proptastic.Proptastic.assume;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * A day on the floor, as the spec doesn't see it: releases restart the desk, and the market takes
 * its time. The spec gives a desk one life and fills an order the moment it's executed; a real day
 * has both, and each is a way past the limit.
 */
final class TradingDay {
  static final long START = 80;
  static final long QUANTITY = 15;
  static final long LIMIT = 100;

  private final ManualClock clock = new ManualClock();
  private final Reopens reopens;
  private final Set<String> placed = new HashSet<>();
  private final Map<String, Instant> sent = new LinkedHashMap<>();
  private ReservationDesk desk;
  private long filled;

  /** A day whose desk opens at the start, and after each release as {@code reopens} opens it. */
  TradingDay(Reopens reopens) {
    this.reopens = reopens;
    this.desk = new ReservationDesk(START, QUANTITY, LIMIT, clock);
  }

  /**
   * How a release opens the desk again, from the position the market has filled: {@code
   * ReservationDesk::reopened}, or {@code ReservationDesk::new} for a desk that starts as new.
   */
  @FunctionalInterface
  interface Reopens {
    ReservationDesk open(long position, long quantity, long limit, InstantSource clock);
  }

  // snippet: trading-day
  /**
   * A worker places an order, once a day, and sends it to the market
   * once the desk approves it.
   */
  void reserve(String order) {
    if (placed.add(order)) {
      desk.reserve(order);
      if (desk.status(order) == ReservationDesk.Status.APPROVED) {
        sent.put(order, clock.instant());
      }
    }
  }

  /** The market fills an order it was sent, and the worker executes it. */
  void fill(String order) {
    if (sent.remove(order) != null) {
      filled += QUANTITY;
      desk.execute(order);
    }
  }

  /**
   * The market takes as long as it ever has: the slowest fill, for the
   * order sent first, as every other order still fills in time.
   */
  void fillSlowly(String order) {
    var first = sent.entrySet().stream().findFirst();
    assume(first.isPresent() && first.get().getKey().equals(order));
    var due = first.get().getValue().plus(ReservationDesk.SLOWEST_FILL);
    if (due.isAfter(clock.instant())) {
      clock.advance(Duration.between(clock.instant(), due));
    }
    fill(order);
  }

  /** A lease passes, while no order is out at the market. */
  void aLeasePasses() {
    if (sent.isEmpty()) {
      clock.advance(ReservationDesk.LEASE);
    }
  }

  /**
   * A release: the desk starts again from the position the market has
   * filled, and what it held in memory is gone.
   */
  void restart() {
    desk = reopens.open(START + filled, QUANTITY, LIMIT, clock);
  }

  /** The market never takes the position past the limit. */
  boolean withinTheLimit() {
    return START + filled <= LIMIT;
  }

  /** The desk counts every fill. */
  boolean countsEveryFill() {
    return desk.position() == START + filled;
  }

  // end snippet

  @Override
  public String toString() {
    return "filled " + (START + filled) + ", sent " + sent.keySet() + ", desk " + desk;
  }
}
