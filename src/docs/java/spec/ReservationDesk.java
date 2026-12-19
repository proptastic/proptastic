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
 * when its lease runs out, by the desk's clock, the capacity returns. A lease outlasts the slowest
 * fill, and a desk reopened after a release takes no order for its first lease, so neither a slow
 * fill nor a restart gives away room an order still holds. The tests plant bugs in subclasses.
 */
public class ReservationDesk {
  /** How long a reservation holds its capacity unless it's executed: past the slowest fill. */
  public static final Duration LEASE = Duration.ofSeconds(60);

  /**
   * The longest the market has taken to fill an order once it's sent. A lease must outlast it: one
   * that ran out first would free the room of an order still filling, and the desk would give it
   * away again.
   */
  public static final Duration SLOWEST_FILL = Duration.ofSeconds(45);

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
  private Instant opens;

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
    this.opens = clock.instant();
  }

  // snippet: desk-reopened
  /**
   * A desk opened again after a release, from the position the market
   * has filled. What the desk before it reserved went with it, and those
   * orders may still fill, so it takes no order until a lease has passed:
   * by then each has filled, and been counted, or run out.
   */
  public static ReservationDesk reopened(
      long position, long quantity, long limit, InstantSource clock) {
    var desk = new ReservationDesk(position, quantity, limit, clock);
    desk.opens = clock.instant().plus(LEASE);
    return desk;
  }

  // end snippet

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
   * lease: one step, so no order slips by. A desk just reopened takes
   * none, and a lease that doesn't outlast the slowest fill is refused.
   */
  public synchronized void reserve(String order) {
    var lease = lease();
    if (lease.compareTo(SLOWEST_FILL) <= 0) {
      var refusal = "a lease of " + lease + " doesn't outlast the slowest fill, ";
      throw new IllegalStateException(refusal + SLOWEST_FILL);
    }
    if (status(order) == Status.NEW) {
      var now = clock.instant();
      var fits = !now.isBefore(opens) && canExecute(held(), quantity);
      if (fits) {
        leases.put(order, now.plus(lease));
      }
      statuses.put(order, fits ? Status.APPROVED : Status.REJECTED);
    }
  }

  /**
   * An order filled: its quantity becomes position, unless the desk
   * rejected it or has counted it. That's so whichever desk approved it,
   * this one or the one before a release, and however late the fill.
   */
  public synchronized void execute(String order) {
    var status = status(order);
    if (status != Status.REJECTED && status != Status.DONE) {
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

  /** An approved order whose lease ran out is expired: its room is free. */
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

  /** How long a reservation holds, for a subclass that plants a short one. */
  protected Duration lease() {
    return LEASE;
  }

  @Override
  public synchronized String toString() {
    var shown = new LinkedHashMap<String, Status>();
    statuses.keySet().forEach(order -> shown.put(order, status(order)));
    return "position " + position + ", reserved " + reserved() + ", " + shown;
  }
}
