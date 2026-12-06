package io.proptastic.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The locks in an interleaving, as few lines as say them: a lock taken and let go with nothing
 * between is one line, {@code locks "account", unlocks "account"}; and where the schedule named one
 * lock in all, a column names it the first time, then says {@code locks, unlocks}, as it can only
 * be that one. With two or more, every line names its lock.
 */
final class Holds {
  private Holds() {}

  /** {@code events}, each hold with nothing between on one line; {@code oneLock}, named once. */
  static List<Interleaving.Event> compacted(List<Interleaving.Event> events, boolean oneLock) {
    var out = new ArrayList<Interleaving.Event>();
    Map<Integer, Set<String>> named = new HashMap<>();
    for (int i = 0; i < events.size(); i++) {
      var event = events.get(i);
      var held = event.held();
      if (held == null) {
        out.add(event);
        continue;
      }
      var verb = held.verb();
      if (i + 1 < events.size() && letGo(event, events.get(i + 1))) {
        verb = "locks and unlocks";
        i++;
      }
      boolean name =
          !oneLock
              || named.computeIfAbsent(event.thread(), thread -> new HashSet<>()).add(held.lock());
      out.add(Interleaving.Event.detail(event.thread(), name ? verb + " " + held.lock() : verb));
    }
    return out;
  }

  /** Whether {@code next} lets go at once the lock {@code event} took, on the same thread. */
  private static boolean letGo(Interleaving.Event event, Interleaving.Event next) {
    var took = event.held();
    var let = next.held();
    return took != null
        && let != null
        && next.thread() == event.thread()
        && took.verb().equals("locks")
        && let.verb().equals("unlocks")
        && took.lock().equals(let.lock());
  }
}
