package io.proptastic;

import io.proptastic.core.HowSure;
import io.proptastic.core.Json;
import io.proptastic.core.NotAllowed;
import io.proptastic.core.Plain;
import io.proptastic.core.Show;
import io.proptastic.core.Step;
import io.proptastic.core.TlaValue;
import io.proptastic.core.Trace;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * A TLA+ spec a stateful test follows, from {@code spec(…)}: every state TLC reached and every step
 * between them, read from its {@code -dump dot,actionlabels} file. The graph keeps a history
 * variable, {@code last = <<"Reserve", B>>}, so each step says which it is and for what: a step the
 * code takes must reach the state the spec's step for it reaches, and a step that changes nothing
 * is allowed only where the spec has no such step. {@link io.proptastic.tla.Followed} adds it to a
 * spec written without it. A state outside the constants the spec was checked with left the model:
 * counted, and the rest of that run isn't checked.
 *
 * @param <S> the state the steps are taken on
 */
public final class Spec<S> {
  private static final Pattern NODE =
      Pattern.compile("^(?<id>-?\\d+) \\[label=\"(?<label>(?:[^\"\\\\]|\\\\.)*)\"(?<rest>.*)$");
  private static final Pattern EDGE =
      Pattern.compile("^(?<from>-?\\d+) -> (?<to>-?\\d+) \\[label=\"(?<action>\\w+)\".*$");
  private static final Pattern VARIABLE =
      Pattern.compile("^(?:/\\\\ )?(?<name>\\w+) = (?<value>.*)$", Pattern.DOTALL);

  private final String name;
  private final String version;
  private final Invariants invariants;
  private final Function<S, Map<String, ?>> projection;
  private final Predicate<S> within;
  private final Map<String, Map<String, Object>> states = new HashMap<>();
  private final Set<String> initial = new LinkedHashSet<>();
  private final Map<String, Set<String>> next = new HashMap<>();
  private final Set<String> actions = new LinkedHashSet<>();
  private int edges;
  private final List<Edge> raw = new ArrayList<>();

  /** An edge as TLC dumped it: its states, and the label TLC gave its action. */
  private record Edge(String from, String to, String label) {}

  private Spec(
      String name, Path graph, Function<S, Map<String, ?>> projection, Predicate<S> within) {
    this.name = name;
    this.version = ModelVersion.tla(name, graph);
    this.invariants = Invariants.beside(name, graph);
    this.projection = projection;
    this.within = within;
  }

  static <S> Spec<S> read(
      String name, Path graph, Function<S, Map<String, ?>> projection, Predicate<S> within) {
    List<String> lines;
    try {
      lines = Files.readAllLines(graph);
    } catch (IOException e) {
      throw new UncheckedIOException(
          Plain.format(
              "couldn't read spec %s's graph %s: run TLC with -dump dot,actionlabels", name, graph),
          e);
    }
    var spec = new Spec<>(name, graph, projection, within);
    lines.forEach(spec::line);
    if (spec.states.values().stream().anyMatch(state -> !state.containsKey("last"))) {
      throw new IllegalArgumentException(
          Plain.format(
              ("spec %s's graph has no `last` history variable, which says which step each edge"
                  + " is: dump it from the module io.proptastic.tla.Followed writes, which adds"
                  + " it, or a step the code silently drops would pass, as every spec allows a"
                  + " step that changes nothing"),
              name));
    }
    spec.raw.forEach(spec::edge);
    return spec;
  }

  private void line(String line) {
    var edge = EDGE.matcher(line);
    if (edge.matches()) {
      raw.add(new Edge(edge.group("from"), edge.group("to"), edge.group("action")));
      return;
    }
    var node = NODE.matcher(line);
    if (node.matches()) {
      states.put(node.group("id"), variables(unescaped(node.group("label"))));
      if (node.group("rest").contains("filled")) {
        initial.add(node.group("id"));
      }
    }
  }

  /**
   * An edge, its action named by the {@code last} it reaches, {@code <<"Reserve", A>>}: a module
   * proptastic wrote labels every edge with the relation's own name.
   */
  private void edge(Edge edge) {
    var action =
        state(edge.to()).get("last") instanceof List<?> last
                && !last.isEmpty()
                && last.get(0) instanceof String recorded
            ? recorded
            : edge.label();
    next.computeIfAbsent(edge.from() + " " + action, any -> new LinkedHashSet<>()).add(edge.to());
    actions.add(action);
    edges++;
  }

  /** TLC's escapes in a label: {@code \\}, {@code \n} and {@code \"}. */
  private static String unescaped(String label) {
    return label
        .replace("\\\\", "\u0000")
        .replace("\\n", "\n")
        .replace("\\\"", "\"")
        .replace("\u0000", "\\");
  }

  /** {@code /\ position = 80\n/\ status = (A :> "new")}: each variable, its value read. */
  private static Map<String, Object> variables(String label) {
    var out = new TreeMap<String, Object>();
    for (var line : label.split("\n(?=/\\\\ )", -1)) {
      var variable = VARIABLE.matcher(line);
      if (variable.matches()) {
        out.put(variable.group("name"), plain(TlaValue.read(variable.group("value"))));
      }
    }
    return out;
  }

  /** A value as both sides compare it: numbers as longs, keys as strings, records as maps. */
  private static @Nullable Object plain(@Nullable Object value) {
    if (value instanceof Set<?> set) {
      return set.stream().map(Spec::plain).collect(Collectors.toSet());
    }
    if (value instanceof Map<?, ?> map) {
      var out = new TreeMap<String, @Nullable Object>();
      map.forEach((key, entry) -> out.put(String.valueOf(key), plain(entry)));
      return out;
    }
    if (value instanceof List<?> list) {
      return list.stream().map(Spec::plain).toList();
    }
    var json = Json.untagged(value);
    return json instanceof Map<?, ?> || json instanceof Collection<?> ? plain(json) : json;
  }

  /** What one property's runs follow: the spec, and what they reached of it. */
  Following following(Map<String, String> unreachable) {
    for (var action : unreachable.keySet()) {
      if (!actions.contains(action)) {
        throw new IllegalArgumentException(
            Plain.format("spec %s has no action %s: it has %s", name, action, actions));
      }
    }
    return new Following(Map.copyOf(unreachable));
  }

  /** Checks each step of one property's runs against the spec, and what they reached. */
  final class Following implements Script.After<S> {
    private final Map<String, String> unreachable;
    private final Map<String, Integer> taken = new LinkedHashMap<>();
    private final Set<String> reached = new LinkedHashSet<>();
    private int runs;
    private int changed;
    private int left;
    private Set<String> at = new LinkedHashSet<>();
    private boolean out;

    private Following(Map<String, String> unreachable) {
      this.unreachable = unreachable;
    }

    @Override
    public void start(S state) {
      runs++;
      out = !within.test(state);
      at = matching(initial, state, null);
      if (!out && at.isEmpty()) {
        throw new IllegalStateException(
            Plain.format(
                "the state steps start from, %s, isn't one of spec %s's initial states",
                Show.of(projected(state)), name));
      }
    }

    @Override
    public void step(S state, List<Step> steps) {
      var step = steps.get(steps.size() - 1);
      if (out || !within.test(state)) {
        out = true;
        left++;
        return;
      }
      var action = action(step);
      var last = lastOf(step);
      var allowed = allowed(action, last);
      var did = matching(allowed, state, last);
      if (!did.isEmpty()) {
        moved(did, action);
        return;
      }
      if (allowed.isEmpty() && unchanged(state)) {
        return; // the spec has no such step here, and the code did nothing
      }
      throw notAllowed(state, steps, allowed, last);
    }

    /**
     * The failure: what the spec allowed, what the code did and what differs, said now; which
     * invariants the code's state keeps, said only if the failure is shown.
     */
    private NotAllowed notAllowed(
        S state, List<Step> steps, Set<String> allowed, List<@Nullable Object> last) {
      var reached = projected(state);
      var detail =
          Plain.format(
                  "  allowed %s\n  did     %s", said(allowed, reached.keySet()), variables(reached))
              + differs(allowed, reached);
      return new NotAllowed(
          name,
          named() + " (TLA+)",
          () -> detail + kept(reached, last),
          new Trace(steps, Trace.stateOf(state), false));
    }

    /**
     * {@code differs reserved 15 → 30 · status[B] rejected → approved}: what the code's state has
     * that the nearest state the spec allowed doesn't; with none allowed, {@code changed}, from the
     * state before the step.
     */
    private String differs(Set<String> allowed, Map<String, ?> did) {
      var label = allowed.isEmpty() ? "changed" : "differs";
      return (allowed.isEmpty() ? at : allowed)
          .stream()
              .map(spec -> Differences.between(shown(state(spec), did.keySet()), did))
              .filter(found -> !found.isEmpty())
              .min(Comparator.comparingInt(List::size))
              .map(found -> "\n  " + label + " " + String.join(" · ", found))
              .orElse("");
    }

    /**
     * Which of the invariants the spec's config names the code's state keeps and breaks, by TLC:
     * run only for the failure that's shown, as the message is read.
     */
    private String kept(Map<String, ?> did, List<@Nullable Object> last) {
      var variables = states.values().iterator().next().keySet();
      return invariants.of(did, variables, last).stream()
          .map(line -> "\n" + line)
          .collect(Collectors.joining());
    }

    /** The run took {@code action} to {@code did}: the edges it reached, and where it is now. */
    private void moved(Set<String> did, String action) {
      at.forEach(from -> did.forEach(to -> reached.add(from + " " + to)));
      at = did;
      taken.merge(action, 1, Integer::sum);
      changed++;
    }

    /** The states the spec's edges for this step reach: its action, its {@code last}. */
    private Set<String> allowed(String action, List<@Nullable Object> last) {
      var allowed = new LinkedHashSet<String>();
      for (var from : at) {
        for (var to : next.getOrDefault(from + " " + action, Set.of())) {
          if (last.equals(state(to).get("last"))) {
            allowed.add(to);
          }
        }
      }
      return allowed;
    }

    /** Whether the state is still the one the run is at. */
    private boolean unchanged(S state) {
      return !matching(at, state, null).isEmpty();
    }

    /** The states the spec allowed, as the code's state is shown: its projected variables. */
    private String said(Set<String> allowed, Set<String> keys) {
      if (allowed.isEmpty()) {
        return "nothing: the spec has no such step here";
      }
      return allowed.stream()
          .map(spec -> variables(shown(state(spec), keys)))
          .collect(Collectors.joining(" or "));
    }

    /**
     * Fails when an action of the spec never came up and isn't said to be unreachable, saying how
     * to see it again: {@code again}, the seed and the rerun line.
     */
    void floor(Runner.Again again) {
      for (var action : actions) {
        boolean came = taken.containsKey(action);
        if (unreachable.containsKey(action) && came) {
          var what = Plain.format("spec %s's action %s", name, action);
          throw new AssertionError(
              io.proptastic.Following.cameUpAnyway(
                  what,
                  taken.getOrDefault(action, 0),
                  unreachable.getOrDefault(action, ""),
                  again));
        }
        if (!came && !unreachable.containsKey(action)) {
          throw new AssertionError(neverCameUp(action, again));
        }
      }
    }

    /** What an action that never came up fails with. */
    private String neverCameUp(String action, Runner.Again again) {
      return Plain.format(
          ("spec %s's action %s never came up in %,d runs%s, so following it said nothing of"
              + " that step: widen the steps, or say why it can't with"
              + " .unreachable(\"%s\", \"…\")%s"),
          name,
          action,
          runs,
          again.seed(),
          action,
          again.rerun());
    }

    /** The spec as a pass's event names it: a model of the kind {@code TLA+}, which proves none. */
    Map<String, Object> model() {
      return io.proptastic.Following.model(name, version, "TLA+", List.of());
    }

    /** Each of the spec's actions as a pass's event lists its outcomes, with the steps it took. */
    List<Map<String, Object>> outcomes() {
      return actions.stream()
          .map(
              action ->
                  io.proptastic.Following.outcome(
                      action, null, taken.getOrDefault(action, 0), unreachable.get(action)))
          .toList();
    }

    /**
     * {@code followed spec Reserve sha256:1a2b3c4d on 100 runs (TLC: 154 states, 129 of 153 edges
     * reached) · actions Reserve 412 · … · left the model 0%}, a warning when over half the
     * changing steps left it, then how sure it is of runs drawn as these were.
     */
    String claim(int passed) {
      int steps = changed + left;
      long share = steps == 0 ? 0 : Math.round(100.0 * left / steps);
      var counted =
          actions.stream()
              .map(
                  action ->
                      unreachable.containsKey(action)
                          ? action + " unreachable (" + unreachable.get(action) + ")"
                          : action + " " + Plain.format("%,d", taken.getOrDefault(action, 0)))
              .collect(Collectors.joining(" · "));
      var claim =
          Plain.format(
                  "followed %s on %,d runs (TLC: %,d states, %,d of %,d edges reached) · actions %s · left the model %d%%",
                  named(), runs, states.size(), reached.size(), edges, counted, share)
              + HowSure.told(passed, HowSure.Unit.RUNS);
      return share > 50
          ? claim
              + "\n! most steps left the model: widen the constants TLC checked, or draw steps"
              + " within them"
          : claim;
    }
  }

  /** {@code spec Reserve sha256:1a2b3c4d}: the spec, and which version of it was followed. */
  private String named() {
    return "spec " + name + " " + version;
  }

  private Map<String, @Nullable Object> projected(S state) {
    var out = new TreeMap<String, @Nullable Object>();
    projection.apply(state).forEach((key, value) -> out.put(key, plain(value)));
    return out;
  }

  /** The spec's state, its variables in {@code keys} only: what's shown of it. */
  private static Map<String, Object> shown(Map<String, Object> state, Set<String> keys) {
    var out = new TreeMap<String, Object>(state);
    out.keySet().retainAll(keys);
    return out;
  }

  /** Those of {@code candidates} the state is: its projection, and {@code last} when given. */
  private Set<String> matching(Set<String> candidates, S state, @Nullable List<?> last) {
    var projected = projected(state);
    var out = new LinkedHashSet<String>();
    for (var candidate : candidates) {
      var spec = state(candidate);
      boolean same =
          projected.entrySet().stream()
              .allMatch(
                  entry -> java.util.Objects.equals(entry.getValue(), spec.get(entry.getKey())));
      if (same && (last == null || last.equals(spec.get("last")))) {
        out.add(candidate);
      }
    }
    return out;
  }

  /** {@code position = 80, status = {A=approved, B=new}}: a state's variables, for people. */
  private static String variables(Map<String, ?> state) {
    return state.entrySet().stream()
        .map(variable -> variable.getKey() + " = " + plainly(variable.getValue()))
        .collect(Collectors.joining(", "));
  }

  /** {@code {A=approved, B=new}}: a compared value, for people. */
  static String plainly(@Nullable Object value) {
    if (value instanceof Map<?, ?> map) {
      return map.entrySet().stream()
          .map(entry -> entry.getKey() + "=" + plainly(entry.getValue()))
          .collect(Collectors.joining(", ", "{", "}"));
    }
    if (value instanceof java.util.Collection<?> items) {
      return items.stream().map(Spec::plainly).collect(Collectors.joining(", ", "[", "]"));
    }
    return Show.visible(String.valueOf(value));
  }

  /** The spec's state by its id, which the graph gave. */
  private Map<String, Object> state(String id) {
    return java.util.Objects.requireNonNull(states.get(id), id);
  }

  /** {@code <<"Reserve", "B">>}: the history variable the spec's step for {@code step} leaves. */
  private static List<@Nullable Object> lastOf(Step step) {
    var last = new ArrayList<@Nullable Object>();
    last.add(action(step));
    step.arguments().forEach(argument -> last.add(plain(argument)));
    return last;
  }

  /** {@code reserve} → {@code Reserve}: the spec's action for a step. */
  private static String action(Step step) {
    return step.name().substring(0, 1).toUpperCase(Locale.ROOT) + step.name().substring(1);
  }
}
