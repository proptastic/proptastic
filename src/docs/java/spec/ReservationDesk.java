package spec;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * A trading desk that reserves capacity before it executes: Reserve.tla's design, with leases.
 * Deciding and reserving is one step, so two orders can't both pass the check on the same
 * position. A reservation is a lease: a worker that dies before executing never comes back, and
 * when its lease runs out, by the desk's clock, the capacity returns. The tests plant bugs in
 * subclasses.
 */
public class ReservationDesk {
  /** How long a reservation holds its capacity unless it's executed. */
  public static final Duration LEASE = Duration.ofSeconds(30);

  /** An order's state, as the spec names it: {@code label()} is the spec's string. */
  public enum Status {
    NEW,
    APPROVED,
    REJECTED,
    DONE,
    EXPIRED;

    public String label() {
      return name().toLowerCase(Locale.ROOT);
    }
  }

  private final long quantity;
  private final long limit;
  private final InstantSource clock;
  private long position;
  private final Map<String, Status> statuses = new LinkedHashMap<>();
  private final Map<String, Instant> leases = new LinkedHashMap<>();

  /** A desk on the system's clock. */
  public ReservationDesk(long start, long quantity, long limit) {
    this(start, quantity, limit, InstantSource.system());
  }

  /** A desk whose leases run out by {@code clock}: a test's, which it moves on. */
  public ReservationDesk(long start, long quantity, long limit, InstantSource clock) {
    this.position = start;
    this.quantity = quantity;
    this.limit = limit;
    this.clock = clock;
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
    return position + reserved();
  }

  /**
   * Decides a new order and, if it fits, reserves its quantity for one
   * lease: one step, so no order slips by.
   */
  public synchronized void reserve(String order) {
    if (status(order) == Status.NEW) {
      var fits = canExecute(held(), quantity);
      if (fits) {
        leases.put(order, clock.instant().plus(LEASE));
      }
      statuses.put(order, fits ? Status.APPROVED : Status.REJECTED);
    }
  }

  /** Executes an approved order: its reservation becomes position. */
  public synchronized void execute(String order) {
    if (status(order) == Status.APPROVED) {
      position += quantity;
      leases.remove(order);
      statuses.put(order, Status.DONE);
    }
  }

  /** What's reserved: the quantity of every lease still running. */
  public synchronized long reserved() {
    var running = leases.keySet().stream().filter(order -> !ranOut(order));
    return quantity * running.count();
  }

  /** An approved order whose lease ran out is expired: it can't execute. */
  public synchronized Status status(String order) {
    var status = statuses.getOrDefault(order, Status.NEW);
    return status == Status.APPROVED && ranOut(order) ? Status.EXPIRED : status;
  }

  private boolean ranOut(String order) {
    var ends = leases.get(order);
    return ends != null && !clock.instant().isBefore(ends);
  }

  // end snippet

  public synchronized long position() {
    return position;
  }

  /** The limit, for a subclass that plants a bug in the check. */
  protected long limit() {
    return limit;
  }

  @Override
  public synchronized String toString() {
    var shown = new LinkedHashMap<String, Status>();
    statuses.keySet().forEach(order -> shown.put(order, status(order)));
    return "position " + position + ", reserved " + reserved() + ", " + shown;
  }
}
