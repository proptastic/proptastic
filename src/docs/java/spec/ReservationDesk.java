package spec;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * A trading desk that reserves capacity before it executes: Trading.tla's "reserve" design, with
 * leases. Deciding and reserving is one step, so two orders can't both pass the check on the same
 * position; a crashed order's reservation expires, and its capacity returns. The tests plant bugs
 * in subclasses.
 */
public class ReservationDesk {
  /** An order's state, as the spec names it: {@code label()} is the spec's string. */
  public enum Status {
    NEW,
    APPROVED,
    REJECTED,
    DONE,
    CRASHED,
    EXPIRED;

    public String label() {
      return name().toLowerCase(Locale.ROOT);
    }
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

  // snippet: desk
  /**
   * Whether an order of {@code amount} fits beside {@code held}, within
   * the limit.
   */
  public boolean canExecute(long held, long amount) {
    return held + amount <= limit;
  }

  /** What an order is checked beside: the position and every reservation. */
  protected long held() {
    return position + reserved;
  }

  /**
   * Decides a new order and reserves its quantity if it fits: one step,
   * so no order slips by.
   */
  public synchronized void reserve(String order) {
    if (status(order) == Status.NEW) {
      var fits = canExecute(held(), quantity);
      reserved += fits ? quantity : 0;
      statuses.put(order, fits ? Status.APPROVED : Status.REJECTED);
    }
  }

  /** Executes an approved order: its reservation becomes position. */
  public synchronized void execute(String order) {
    if (status(order) == Status.APPROVED) {
      position += quantity;
      reserved -= quantity;
      statuses.put(order, Status.DONE);
    }
  }

  /**
   * The worker handling an approved order stopped, still holding its
   * reservation.
   */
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

  /** The limit, for a subclass that plants a bug in the check. */
  protected long limit() {
    return limit;
  }

  @Override
  public synchronized String toString() {
    return "position " + position + ", reserved " + reserved + ", " + statuses;
  }
}
