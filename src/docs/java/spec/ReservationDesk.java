package spec;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The design TLC chose, from Trading.tla's "reserve" with leases: an order reserves capacity first,
 * and only a reserved order executes. Deciding and reserving is one atomic step, so two orders
 * can't both pass the check on the same position. A crashed order's reservation expires, and its
 * capacity returns. The tests plant the walkthrough's bugs in subclasses.
 */
public class ReservationDesk {
  /** An order's state, as the spec names it. */
  public enum Status {
    NEW,
    APPROVED,
    REJECTED,
    DONE,
    CRASHED,
    EXPIRED
  }

  private final long quantity;
  private final long limit;
  private long position;
  private long reserved;
  private final Map<String, Status> statuses = new LinkedHashMap<>();

  public ReservationDesk(long start, long quantity, long limit) {
    this.position = start;
    this.quantity = quantity;
    this.limit = limit;
  }

  // snippet: walkthrough-desk
  /**
   * The calculation Lean proves: an order fits when what's held, plus it, stays within the limit
   * ({@code canExecute}, with {@code execution_is_safe} proved).
   */
  public boolean canExecute(long held, long amount) {
    return held + amount <= limit;
  }

  /** What an order is checked beside: the position and every reservation. */
  protected long held() {
    return position + reserved;
  }

  protected long limit() {
    return limit;
  }

  /** Reserves the order's quantity if it fits beside what's held and reserved: one atomic step. */
  public synchronized void reserve(String order) {
    if (status(order) != Status.NEW) {
      return;
    }
    if (canExecute(held(), quantity)) {
      reserved += quantity;
      statuses.put(order, Status.APPROVED);
    } else {
      statuses.put(order, Status.REJECTED);
    }
  }

  /** Executes a reserved order: its reservation becomes position. */
  public synchronized void execute(String order) {
    if (status(order) == Status.APPROVED) {
      position += quantity;
      reserved -= quantity;
      statuses.put(order, Status.DONE);
    }
  }

  /** The order's worker stopped mid-flight, holding its reservation. */
  public synchronized void crash(String order) {
    if (status(order) == Status.APPROVED) {
      statuses.put(order, Status.CRASHED);
    }
  }

  /** A crashed order's lease ran out: its capacity returns. */
  public synchronized void expire(String order) {
    if (status(order) == Status.CRASHED) {
      reserved -= quantity;
      statuses.put(order, Status.EXPIRED);
    }
  }

  // end snippet

  public synchronized Status status(String order) {
    return statuses.getOrDefault(order, Status.NEW);
  }

  public synchronized long position() {
    return position;
  }

  public synchronized long reserved() {
    return reserved;
  }

  @Override
  public synchronized String toString() {
    return "position " + position + ", reserved " + reserved + ", " + statuses;
  }
}
