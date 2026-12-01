package tla;

import io.proptastic.Steps;
import io.proptastic.core.NotAllowed;
import io.proptastic.core.Step;
import io.proptastic.core.Trace;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Spike: a TLA+ spec's state graph as a spec the steps follow. After every step, the state before
 * it and the state after are projected into TLC's own labels; the step is allowed when the spec has
 * an edge of the step's action between them, or the state didn't change (a stuttering step, which
 * every TLA+ spec allows). A state outside the spec's small model left it: counted, not a failure.
 */
final class TlaSpec<S> implements Steps.Follows<S> {
  private final String name;
  private final StateGraph graph;
  private final Function<S, String> label;
  private final java.util.function.Predicate<S> within;
  private @org.jspecify.annotations.Nullable Boolean wasWithin;
  int checked;
  int left;

  /**
   * Steps the spec allowed more than one way, where an equality check would have rejected all but
   * one.
   */
  int ambiguous;

  final Set<String> reached = new HashSet<>();
  final Set<String> actions = new HashSet<>();

  /**
   * @param within whether a state is inside the bounds the spec was checked with, its constants
   *     alone: a state inside them that the graph doesn't hold is one the spec never reaches
   */
  TlaSpec(
      String name,
      StateGraph graph,
      Function<S, String> label,
      java.util.function.Predicate<S> within) {
    this.name = name;
    this.graph = graph;
    this.label = label;
    this.within = within;
  }

  @Override
  public Object before(S state) {
    wasWithin = within.test(state);
    return label.apply(state);
  }

  @Override
  public void after(Object before, S state, List<Step> taken) {
    var after = label.apply(state);
    if (after.equals(before)) {
      return;
    }
    if (!Boolean.TRUE.equals(wasWithin) || !within.test(state)) {
      left++;
      return;
    }
    var from = graph.state((String) before).orElseThrow();
    var to = graph.state(after);
    var step = taken.get(taken.size() - 1);
    var action = action(step);
    var allowed = graph.next(from, action);
    if (to.isEmpty() || !allowed.contains(to.get())) {
      throw new NotAllowed(
          name, detail(allowed, after, action), new Trace(taken, Trace.stateOf(state), false));
    }
    checked++;
    // a settle the spec allows in more than one order, where the code settles the oldest
    if (action.equals("Settle") && allowed.size() > 1) {
      ambiguous++;
    }
    actions.add(action);
    reached.add(from + " " + to.get());
  }

  private String detail(Set<String> allowed, String after, String action) {
    var said =
        allowed.isEmpty()
            ? "no " + action + " step from there"
            : allowed.stream()
                .map(graph::label)
                .map(TlaSpec::flat)
                .collect(Collectors.joining(" or "));
    return "  spec allows → " + said + "\n  code did    → " + flat(after);
  }

  private static String flat(String label) {
    return label.replace("\n", " ");
  }

  /** {@code settle} → {@code Settle}: the spec's action for a step. */
  private static String action(Step step) {
    return step.name().substring(0, 1).toUpperCase(Locale.ROOT) + step.name().substring(1);
  }
}
