package io.proptastic;

import io.proptastic.core.Plain;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * What a pass of steps on threads searched: for each run, the most preemptions within which it ran
 * every schedule, and how many schedules that is. A run cut short by {@link Threads#MOST_SCHEDULES}
 * claims only the bounds it finished.
 */
final class Searched {
  /**
   * One run's search: every schedule with up to {@code bound} preemptions, {@code schedules} of
   * them; a bound of -1 is a run that finished none, and its first schedules are all it ran.
   */
  record Run(int bound, int schedules) {
    static final Run NONE = new Run(-1, 0);
  }

  private final List<Run> runs = new ArrayList<>();
  private boolean overBudget;

  void add(Run run) {
    // a run nondeterministic runs again is no run of its own
    if (!Determinism.runningAgain()) {
      runs.add(run);
    }
  }

  /** A schedule in which a step passed its points' budget (decision 74). */
  void overBudget() {
    overBudget = true;
  }

  /**
   * The warnings a pass gives: when a step ran on past its points' budget, if one did; and each
   * call the rewritten code made that no point can be put inside, once (decision 65).
   */
  String warning() {
    var warnings = new StringBuilder();
    if (overBudget) {
      warnings.append(
          Plain.format(
              ("\n! a step passed %,d switch points in its own code: past them it ran without"
                  + " switching, so a race later in it can be missed"),
              Schedule.POINT_BUDGET));
    }
    for (var where : Points.unsaid()) {
      warnings.append("\n! ").append(where).append(": a race there can be missed");
    }
    return warnings.toString();
  }

  int runs() {
    return runs.size();
  }

  /**
   * {@code every schedule with up to 2 preemptions: 4,812}, or where some runs were cut short,
   * {@code every schedule with up to 2 preemptions on 97 runs, up to 1 on 3: 7,700}.
   */
  String said() {
    var byBound = new TreeMap<Integer, Integer>(Comparator.reverseOrder());
    long schedules = 0;
    for (var run : runs) {
      byBound.merge(run.bound(), 1, Integer::sum);
      schedules += run.schedules();
    }
    var parts = new ArrayList<String>();
    boolean first = true;
    for (Map.Entry<Integer, Integer> entry : byBound.entrySet()) {
      parts.add(part(entry.getKey(), entry.getValue(), first, byBound.size() == 1));
      first = false;
    }
    return String.join(", ", parts) + Plain.format(": %,d", schedules);
  }

  /** One bound's share of the runs, worded as the first part or a later one. */
  private static String part(int bound, int runs, boolean first, boolean only) {
    var onRuns = only ? "" : Plain.format(" on %,d %s", runs, runs == 1 ? "run" : "runs");
    if (bound < 0) {
      return Plain.format("the first %,d schedules%s", Threads.MOST_SCHEDULES, onRuns);
    }
    var preemptions = bound == 1 ? "preemption" : "preemptions";
    return first
        ? Plain.format("every schedule with up to %,d %s%s", bound, preemptions, onRuns)
        : Plain.format("up to %,d%s", bound, onRuns);
  }
}
