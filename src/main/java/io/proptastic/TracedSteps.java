package io.proptastic;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The steps one property's runs took, each distinct step once: the state before it, the step as the
 * spec's {@code last} names it, and the state after. Every spec variable is given, so whether the
 * spec allows a step depends on nothing else, and what TLC said of it is kept: a step is judged
 * once, however often the runs, or a shrink, take it.
 */
final class TracedSteps {
  /**
   * A step, by the ids of its states and its {@code last}, from 1; a run's first state is a step
   * with no {@code last} and no state after, as TLC judges whether the spec starts there.
   */
  record Step(int before, int last, int after) {
    static Step start(int state) {
      return new Step(state, 0, 0);
    }

    boolean first() {
      return last == 0;
    }
  }

  /** What TLC said of a step. */
  enum Verdict {
    /** The spec's step for it: what the step's action, with its arguments, reaches. */
    TAKEN,
    /** It changed nothing, where the spec has no such step. */
    UNCHANGED,
    /** Not one the spec allows; for a first state, not one it starts from. */
    NOT_ALLOWED
  }

  private final Map<Map<String, @Nullable Object>, Integer> stateIds = new HashMap<>();
  private final List<Map<String, @Nullable Object>> states = new ArrayList<>();
  private final Map<List<@Nullable Object>, Integer> lastIds = new HashMap<>();
  private final List<List<@Nullable Object>> lasts = new ArrayList<>();
  private final Map<Step, Long> taken = new LinkedHashMap<>();
  private final Map<Step, Verdict> verdicts = new HashMap<>();

  /** The id of {@code state}, a spec variable to each value. */
  int state(Map<String, @Nullable Object> state) {
    return stateIds.computeIfAbsent(
        state,
        any -> {
          states.add(state);
          return states.size();
        });
  }

  /** The id of {@code last}, {@code <<"Reserve", "B">>}. */
  int last(List<@Nullable Object> last) {
    return lastIds.computeIfAbsent(
        last,
        any -> {
          lasts.add(last);
          return lasts.size();
        });
  }

  Map<String, @Nullable Object> state(int id) {
    return states.get(id - 1);
  }

  List<@Nullable Object> last(int id) {
    return lasts.get(id - 1);
  }

  /** A run took {@code step}, or started from it: counted, unless the run is one run again. */
  void took(Step step) {
    taken.merge(step, (long) Determinism.one(), Long::sum);
  }

  /** What TLC said of {@code step}, if it has. */
  Optional<Verdict> verdict(Step step) {
    return Optional.ofNullable(verdicts.get(step));
  }

  /** The steps the runs took that TLC hasn't judged, in the order they were first taken. */
  List<Step> unjudged() {
    return taken.keySet().stream().filter(step -> !verdicts.containsKey(step)).toList();
  }

  /** What TLC said of each of some steps. */
  void judged(Map<Step, Verdict> said) {
    verdicts.putAll(said);
  }

  /** Whether TLC said any step the runs took isn't allowed. */
  boolean anyNotAllowed() {
    return verdicts.containsValue(Verdict.NOT_ALLOWED);
  }

  /** How many steps the runs took, first states left out. */
  long steps() {
    return taken.entrySet().stream()
        .filter(entry -> !entry.getKey().first())
        .mapToLong(Map.Entry::getValue)
        .sum();
  }

  /** How many distinct steps the runs took, first states left out. */
  long distinct() {
    return taken.keySet().stream().filter(step -> !step.first()).count();
  }

  /**
   * How many steps the runs took of each action: those TLC said were the spec's step for them, or
   * every step when TLC hasn't judged them.
   */
  Map<String, Long> byAction() {
    var out = new LinkedHashMap<String, Long>();
    taken.forEach(
        (step, times) -> {
          var verdict = verdicts.get(step);
          if (!step.first() && (verdict == null || verdict == Verdict.TAKEN)) {
            out.merge(String.valueOf(last(step.last()).get(0)), times, Long::sum);
          }
        });
    return out;
  }
}
