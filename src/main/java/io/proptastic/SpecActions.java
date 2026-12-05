package io.proptastic;

import io.proptastic.core.Plain;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * A spec's actions, as a pass counts the steps of each and the floor holds them: every action came
 * up, or {@code .unreachable} says why it can't.
 *
 * @param spec the spec's name
 * @param actions its actions, in its order
 * @param unreachable the actions said to be unreachable, and why
 */
record SpecActions(String spec, List<String> actions, Map<String, String> unreachable) {
  SpecActions {
    for (var action : unreachable.keySet()) {
      if (!actions.contains(action)) {
        throw new IllegalArgumentException(
            Plain.format("spec %s has no action %s: it has %s", spec, action, actions));
      }
    }
    actions = List.copyOf(actions);
    unreachable = Map.copyOf(unreachable);
  }

  /**
   * Fails when an action never came up in {@code runs} and isn't said to be unreachable, or came up
   * though it's said to be, saying how to see it again: {@code again}, the seed and the rerun line.
   */
  void floor(Map<String, Long> taken, int runs, Runner.Again again) {
    for (var action : actions) {
      boolean came = taken.containsKey(action);
      if (unreachable.containsKey(action) && came) {
        var what = Plain.format("spec %s's action %s", spec, action);
        throw new AssertionError(
            Following.cameUpAnyway(
                what, taken.getOrDefault(action, 0L).intValue(), unreachable.get(action), again));
      }
      if (!came && !unreachable.containsKey(action)) {
        throw new AssertionError(neverCameUp(action, runs, again));
      }
    }
  }

  /** What an action that never came up fails with. */
  private String neverCameUp(String action, int runs, Runner.Again again) {
    return Plain.format(
        ("spec %s's action %s never came up in %,d runs%s, so following it said nothing of"
            + " that step: widen the steps, or say why it can't with"
            + " .unreachable(\"%s\", \"…\")%s"),
        spec,
        action,
        runs,
        again.seed(),
        action,
        again.rerun());
  }

  /** Each action as a pass's event lists its outcomes, with the steps it took. */
  List<Map<String, Object>> outcomes(Map<String, Long> taken) {
    return actions.stream()
        .map(
            action ->
                Following.outcome(
                    action,
                    null,
                    taken.getOrDefault(action, 0L).intValue(),
                    unreachable.get(action)))
        .toList();
  }

  /** {@code Reserve 412 · Expire unreachable (no clock here)}: each action, as a pass says it. */
  String counted(Map<String, Long> taken) {
    return actions.stream()
        .map(
            action ->
                unreachable.containsKey(action)
                    ? action + " unreachable (" + unreachable.get(action) + ")"
                    : action + " " + Plain.format("%,d", taken.getOrDefault(action, 0L)))
        .collect(Collectors.joining(" · "));
  }

  /** The share of {@code steps} that left the model, in whole percent. */
  static long share(long left, long steps) {
    return steps == 0 ? 0 : Math.round(100.0 * left / steps);
  }

  /** The warning a pass ends with when over half the changing steps left the model. */
  static String warned(long share) {
    return share > 50
        ? "\n! most steps left the model: widen the constants TLC checked, or draw steps within them"
        : "";
  }
}
