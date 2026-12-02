package io.proptastic;

import java.util.ArrayList;
import java.util.List;

/**
 * Every schedule with at most {@code bound} preemptions, one after another, depth first: each
 * schedule is the picks made at its points, and the next changes the last pick that has another
 * option within the bound. A preemption is going on with another thread when the running one could
 * have gone on; when it's done or waiting, any thread may go on for free. Most concurrency bugs
 * need two preemptions or fewer (CHESS's iterative context bounding, Musuvathi and Qadeer, 2007).
 */
final class Explorer implements Schedule.Picker {
  private final int bound;
  private final List<Pick> path = new ArrayList<>();
  private int at;

  /** A point's pick: which option, of how many, and whether any but the first preempts. */
  private static final class Pick {
    int chosen;
    final int options;
    final boolean preempts;

    Pick(int options, boolean preempts) {
      this.options = options;
      this.preempts = preempts;
    }
  }

  Explorer(int bound) {
    this.bound = bound;
  }

  @Override
  public int pick(int options, boolean preempts) {
    if (at < path.size()) {
      var pick = path.get(at++);
      if (pick.options != options) {
        throw new IllegalStateException(
            "the steps ran differently on the same schedule: they must decide the same way each"
                + " time, by their state and arguments alone, not by time or by threads of"
                + " their own");
      }
      return pick.chosen;
    }
    path.add(new Pick(options, preempts));
    at++;
    return 0;
  }

  /** Moves to the next schedule, if there's one within the bound. */
  boolean next() {
    at = 0;
    for (int i = path.size() - 1; i >= 0; i--) {
      var pick = path.get(i);
      int cost = pick.preempts ? 1 : 0;
      if (pick.chosen + 1 < pick.options && preemptions(i) + cost <= bound) {
        pick.chosen++;
        path.subList(i + 1, path.size()).clear();
        return true;
      }
    }
    return false;
  }

  /** The preemptions the picks before {@code end} make. */
  private int preemptions(int end) {
    int made = 0;
    for (int i = 0; i < end; i++) {
      var pick = path.get(i);
      if (pick.preempts && pick.chosen > 0) {
        made++;
      }
    }
    return made;
  }
}
