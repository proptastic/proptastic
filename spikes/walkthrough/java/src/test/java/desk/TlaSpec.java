package desk;

import io.proptastic.Steps;
import io.proptastic.core.NotAllowed;
import io.proptastic.core.Step;
import io.proptastic.core.Trace;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Spike: a TLA+ spec's state graph as a spec the steps follow. The spec keeps a history variable,
 * {@code last = <<"Reserve", B>>}, so each edge says which step it is and for what: a step that
 * changes the state must reach the state the spec's edge for that step reaches; a step that changes
 * nothing is allowed only where the spec's step isn't enabled for those arguments, so a step the
 * code silently drops is caught. A state outside the spec's constants left the model: counted, not
 * failed.
 */
final class TlaSpec<S> implements Steps.Follows<S> {
  /** Where the state's label has the step taken last. */
  static final String LAST = "@LAST@";

  private static final String INIT = "<<\"Init\">>";

  private final String name;
  private final StateGraph graph;
  private final Function<S, String> label;
  private final Predicate<S> within;
  private String last = INIT;
  private boolean wasWithin;
  int checked;
  int left;
  int stutters;
  final Set<String> reached = new HashSet<>();
  final Set<String> actions = new HashSet<>();

  /**
   * @param label the state as TLC labels it, {@link #LAST} where its {@code last} goes
   * @param within whether a state is inside the constants the spec was checked with
   */
  TlaSpec(String name, StateGraph graph, Function<S, String> label, Predicate<S> within) {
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
    if (taken.size() == 1) {
      last = INIT; // a new run
    }
    var step = taken.get(taken.size() - 1);
    if (!wasWithin || !within.test(state)) {
      left++;
      return;
    }
    var action = action(step);
    var stepLast = "<<\"%s\", %s>>".formatted(action, step.arguments().stream().map(String::valueOf).collect(Collectors.joining(", ")));
    var beforeLabel = ((String) before).replace(LAST, last);
    var from =
        graph
            .state(beforeLabel)
            .orElseThrow(() -> new IllegalStateException("not a state of the spec: " + beforeLabel));
    var allowed = graph.next(from, action);
    var forThisStep = allowed.stream().filter(next -> graph.label(next).contains("/\\ last = " + stepLast + "\n")).collect(Collectors.toSet());
    var after = label.apply(state);
    if (after.equals(before)) {
      if (!forThisStep.isEmpty()) {
        throw notAllowed(state, taken, "  spec allows → " + said(forThisStep) + "\n  code did    → nothing");
      }
      stutters++;
      return;
    }
    var to = graph.state(after.replace(LAST, stepLast));
    if (to.isEmpty() || !forThisStep.contains(to.get())) {
      throw notAllowed(state, taken, "  spec allows → " + (forThisStep.isEmpty() ? "no " + action + " step for these arguments" : said(forThisStep)) + "\n  code did    → " + flat(after.replace(LAST, stepLast)));
    }
    checked++;
    actions.add(action);
    reached.add(from + " " + to.get());
    last = stepLast;
  }

  private NotAllowed notAllowed(S state, List<Step> taken, String detail) {
    return new NotAllowed(name, detail, new Trace(taken, Trace.stateOf(state), false));
  }

  private String said(Set<String> states) {
    return states.stream().map(graph::label).map(TlaSpec::flat).collect(Collectors.joining(" or "));
  }

  private static String flat(String label) {
    return label.replace("\n", " ");
  }

  /** {@code reserve} → {@code Reserve}: the spec's action for a step. */
  private static String action(Step step) {
    return step.name().substring(0, 1).toUpperCase(Locale.ROOT) + step.name().substring(1);
  }
}
