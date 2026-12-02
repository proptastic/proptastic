package inherited;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The trading desk as the guide inherits it: an order is checked against the position, and
 * executed later. Each method is {@code synchronized}, so no two run at once, but other orders'
 * steps can run between one order's check and its execution.
 */
public class TradingDesk {
  /** An order's state: {@code label()} is how the spec spells it. */
  public enum Status {
    NEW,
    APPROVED,
    REJECTED,
    DONE;

    public String label() {
      return name().toLowerCase(Locale.ROOT);
    }
  }

  private final long quantity;
  private final long limit;
  private long position;
  private final Map<String, Status> statuses = new LinkedHashMap<>();
  private final List<String> fills = new ArrayList<>();

  public TradingDesk(long start, long quantity, long limit) {
    this.position = start;
    this.quantity = quantity;
    this.limit = limit;
  }

  // snippet: inherited-desk
  /** Approves a new order if it fits beside the position, else rejects it. */
  public synchronized void check(String order) {
    if (status(order) == Status.NEW) {
      var fits = position + quantity <= limit;
      statuses.put(order, fits ? Status.APPROVED : Status.REJECTED);
    }
  }

  /** Executes an approved order: the position takes its quantity. */
  public synchronized void execute(String order) {
    if (status(order) == Status.APPROVED) {
      position += quantity;
      statuses.put(order, Status.DONE);
      fills.add(order);
    }
  }

  // end snippet

  public synchronized Status status(String order) {
    return statuses.getOrDefault(order, Status.NEW);
  }

  public synchronized long position() {
    return position;
  }

  /** The orders executed, in the order they were: the record reports read. */
  public synchronized List<String> fills() {
    return List.copyOf(fills);
  }

  @Override
  public synchronized String toString() {
    return "position " + position + ", " + statuses;
  }
}
