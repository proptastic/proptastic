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
 * <p>With no graph beside the spec, as the build writes none for a spec with more states than a
 * graph worth committing, it's followed by TLC traces: once the runs are done, each distinct step
 * they took goes to TLC, which judges it at the constants the spec's config sets.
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

  /** The spec's files, when it has no graph and its steps go to TLC. */
  private final @Nullable SpecConfig traced;

  private final Map<String, Map<String, Object>> states = new HashMap<>();
  private final Set<String> initial = new LinkedHashSet<>();
  private final Map<String, Set<String>> next = new HashMap<>();
  private final Set<String> actions = new LinkedHashSet<>();
  private int edges;
  private final List<Edge> raw = new ArrayList<>();

  /** An edge as TLC dumped it: its states, and the label TLC gave its action. */
  private record Edge(String from, String to, String label) {}

  private Spec(
      String name,
      Path graph,
      Function<S, Map<String, ?>> projection,
      Predicate<S> within,
      @Nullable SpecConfig traced) {
    this.name = name;
    this.version = ModelVersion.tla(name, graph);
    this.invariants = Invariants.beside(name, graph);
    this.projection = projection;
    this.within = within;
    this.traced = traced;
  }

  /**
   * Spec {@code name} by its graph; with none there, but the spec and its config beside where it
   * goes, by TLC traces.
   */
  static <S> Spec<S> read(
      String name, Path graph, Function<S, Map<String, ?>> projection, Predicate<S> within) {
    if (!Files.exists(graph)) {
      var files = SpecConfig.beside(name, graph);
      if (files.found()) {
        return new Spec<>(name, graph, projection, within, files);
      }
    }
    return graphed(name, graph, projection, within);
  }

  /** Spec {@code name} by its graph, TLC's dump of every state and step. */
  private static <S> Spec<S> graphed(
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
    var spec = new Spec<>(name, graph, projection, within, null);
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
  static @Nullable Object plain(@Nullable Object value) {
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

  /**
   * One property's runs following the spec: checked as they go, by its graph, or by TLC once they
   * ran, which then judges them as they go again to fail at the first step it didn't allow.
   */
  interface Route<S> extends Script.After<S> {
    /** Fails when an action never came up and isn't said to be unreachable. */
    void floor(Runner.Again again);

    /** The spec as a pass's event names it. */
    Map<String, Object> model();

    /** Each of the spec's actions as a pass's event lists its outcomes. */
    List<Map<String, Object>> outcomes();

    /** What a pass prints: what was followed, and how sure it is. */
    String claim(int passed);

    /** What judges the runs once they all ran; none when each step was checked as it was taken. */
    default Runner.@Nullable Later later() {
      return null;
    }
  }

  /** What one property's runs follow: the spec, and what they reached of it. */
  Route<S> following(Map<String, String> unreachable) {
    if (traced != null) {
      return new SpecTraces<>(this, traced, unreachable);
    }
    return new Following(new SpecActions(name, List.copyOf(actions), unreachable));
  }

  /** Checks each step of one property's runs against the spec, and what they reached. */
  final class Following implements Route<S> {
    private final SpecActions spec;
    private final Map<String, Long> taken = new LinkedHashMap<>();
    private final Set<String> reached = new LinkedHashSet<>();
    private int runs;
    private int changed;
    private int left;
    private Set<String> at = new LinkedHashSet<>();
    private boolean out;

    private Following(SpecActions spec) {
      this.spec = spec;
    }

    @Override
    public void start(S state) {
      runs += Determinism.one();
      out = !within.test(state);
      at = matching(initial, state, null);
      if (!out && at.isEmpty()) {
        throw startsElsewhere(projected(state));
      }
    }

    @Override
    public void step(S state, List<Step> steps) {
      var step = steps.get(steps.size() - 1);
      if (out || !within.test(state)) {
        out = true;
        left += Determinism.one();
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
      var keys = reached.keySet();
      var detail = detail(shownAll(allowed, keys), shownAll(at, keys), reached);
      return new NotAllowed(
          name,
          named() + " (TLA+)",
          () -> detail + kept(reached, last),
          new Trace(steps, Trace.stateOf(state), false));
    }

    /** The spec's states by id, each its variables in {@code keys} only. */
    private List<Map<String, Object>> shownAll(Set<String> ids, Set<String> keys) {
      return ids.stream().map(id -> shown(state(id), keys)).toList();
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
      if (!Determinism.runningAgain()) {
        taken.merge(action, 1L, Long::sum);
        changed++;
      }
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

    @Override
    public void floor(Runner.Again again) {
      spec.floor(taken, runs, again);
    }

    /** The spec as a pass's event names it: a model of the kind {@code TLA+}, which proves none. */
    @Override
    public Map<String, Object> model() {
      return io.proptastic.Following.model(name, version, "TLA+", List.of());
    }

    @Override
    public List<Map<String, Object>> outcomes() {
      return spec.outcomes(taken);
    }

    /**
     * {@code followed spec Reserve sha256:1a2b3c4d on 100 runs (TLC: 154 states, 129 of 153 edges
     * reached) · actions Reserve 412 · … · left the model 0%}, a warning when over half the
     * changing steps left it, then how sure it is of runs drawn as these were.
     */
    @Override
    public String claim(int passed) {
      long share = SpecActions.share(left, changed + left);
      return Plain.format(
              "followed %s on %,d runs (TLC: %,d states, %,d of %,d edges reached) · actions %s · left the model %d%%",
              named(), runs, states.size(), reached.size(), edges, spec.counted(taken), share)
          + HowSure.told(passed, HowSure.Unit.RUNS)
          + SpecActions.warned(share);
    }
  }

  /**
   * {@code allowed …}, {@code did …} and, nearest the state the code reached, {@code differs …}:
   * what the spec allowed from {@code before}, what the code did, and what differs; with nothing
   * allowed, what {@code changed} from the state before the step.
   */
  static String detail(
      List<? extends Map<String, ?>> allowed,
      List<? extends Map<String, ?>> before,
      Map<String, ?> did) {
    var said =
        allowed.isEmpty()
            ? "nothing: the spec has no such step here"
            : allowed.stream().map(Spec::variables).collect(Collectors.joining(" or "));
    var label = allowed.isEmpty() ? "changed" : "differs";
    var differs =
        (allowed.isEmpty() ? before : allowed)
            .stream()
                .map(spec -> Differences.between(spec, did))
                .filter(found -> !found.isEmpty())
                .min(Comparator.comparingInt(List::size))
                .map(found -> "\n  " + label + " " + String.join(" · ", found))
                .orElse("");
    return Plain.format("  allowed %s\n  did     %s", said, variables(did)) + differs;
  }

  /** {@code spec Reserve sha256:1a2b3c4d}: the spec, and which version of it was followed. */
  String named() {
    return "spec " + name + " " + version;
  }

  /** The spec's variables the state gives, each value as both sides compare it. */
  Map<String, @Nullable Object> projected(S state) {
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
  static String variables(Map<String, ?> state) {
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

  /** What a run whose first state isn't one the spec starts from fails with. */
  IllegalStateException startsElsewhere(Map<String, ?> projected) {
    return new IllegalStateException(
        Plain.format(
            "the state steps start from, %s, isn't one of spec %s's initial states",
            Show.of(projected), name));
  }

  /** The spec's name. */
  String name() {
    return name;
  }

  /** The spec's version, as a pass names it. */
  String version() {
    return version;
  }

  /** Whether the state is within the constants the spec was checked with. */
  boolean within(S state) {
    return within.test(state);
  }

  /** The spec's state by its id, which the graph gave. */
  private Map<String, Object> state(String id) {
    return java.util.Objects.requireNonNull(states.get(id), id);
  }

  /** {@code <<"Reserve", "B">>}: the history variable the spec's step for {@code step} leaves. */
  static List<@Nullable Object> lastOf(Step step) {
    var last = new ArrayList<@Nullable Object>();
    last.add(action(step));
    step.arguments().forEach(argument -> last.add(plain(argument)));
    return last;
  }

  /** {@code reserve} → {@code Reserve}: the spec's action for a step. */
  static String action(Step step) {
    return step.name().substring(0, 1).toUpperCase(Locale.ROOT) + step.name().substring(1);
  }
}
