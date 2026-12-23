package io.proptastic;

import io.proptastic.core.Show;
import io.proptastic.core.Trace;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/// Whether the calls of one schedule could have happened one at a time: some order of them that
/// keeps real time (a call that returned before another started comes first) where, taken one at a
/// time on a new state, every step ends as it did on its thread, every invariant holds, and the
/// state ends saying what the shared one says, when it says anything. The search is Wing and Gong's
/// (1993), with Lowe's cache of what's done and the state it left (2017), when the state has a
/// `toString`.
final class Linearizer<S> {
  /// The most steps taken one at a time while searching, before giving up.
  private static final int BUDGET = 200_000;

  private final Script<S> script;
  private final List<Script.Drawn> first;
  private final List<Schedule.Call> calls;
  private final Optional<String> shared;
  private final boolean onModel;
  private final Set<String> seen = new HashSet<>();
  private int taken;
  private Closest closest = new Closest(List.of(), null, "", null);

  /// Every order tried and where it stopped, by its text, while [#tried()] searches.
  private @Nullable Map<String, Tried> collected;

  /// The furthest the search got: the order that fitted, then the call that didn't fit after it and
  /// how it ended one at a time; no call when every one fitted but the state ended otherwise. When
  /// the call ended as it did on its thread but broke an invariant, that invariant's name.
  record Closest(
      List<String> fitted, Schedule.@Nullable Call call, String got, @Nullable String invariant) {}

  /// One order tried one at a time, as far as it went: the calls that fitted, as they ended, then
  /// how it stopped: the call that didn't fit and how it ended alone, `withdraw(1) → false`, or,
  /// `ended`, the state that order left, unlike the threads'.
  record Tried(List<String> fitted, String stopped, boolean ended) {
    Tried {
      fitted = List.copyOf(fitted);
    }
  }

  Linearizer(Script<S> script, List<Script.Drawn> first, List<Schedule.Call> calls, Object state) {
    this.script = script;
    this.first = first;
    this.calls = calls;
    this.shared = Trace.stateOf(state);
    this.onModel = false;
  }

  /// Whether `calls`, the first steps' among them, could have happened one at a time on the model
  /// `script` starts from. Only how each step ended is compared: a model is a type of its own, and
  /// says its state its own way.
  private Linearizer(Script<S> script, List<Schedule.Call> calls) {
    this.script = script;
    this.first = List.of();
    this.calls = calls;
    this.shared = Optional.empty();
    this.onModel = true;
  }

  /// The search of `calls` on the model `script` starts from.
  static <S> Linearizer<S> onModel(Script<S> script, List<Schedule.Call> calls) {
    return new Linearizer<>(script, calls);
  }

  /// Whether the steps are taken on a model, not on the code.
  boolean onModel() {
    return onModel;
  }

  /// The calls the threads made, in the order they returned.
  List<Schedule.Call> calls() {
    return calls;
  }

  /// The state the threads left, as it says it, when it does.
  Optional<String> shared() {
    return shared;
  }

  /// None if some order fits; else the closest the search came.
  Optional<Closest> check() throws Throwable {
    var order = new ArrayList<Schedule.Call>();
    return search(0L, order) ? Optional.empty() : Optional.of(closest);
  }

  /// Every order the search tried, where none fits, in the order it tried them, each once: the
  /// search again, from the start, keeping each dead end it meets.
  List<Tried> tried() throws Throwable {
    collected = new LinkedHashMap<>();
    seen.clear();
    taken = 0;
    try {
      search(0L, new ArrayList<>());
      return List.copyOf(collected.values());
    } finally {
      collected = null;
    }
  }

  private boolean search(long done, List<Schedule.Call> order) throws Throwable {
    if (order.size() == calls.size()) {
      return endsTheSame(order);
    }
    for (int i = 0; i < calls.size(); i++) {
      if ((done & (1L << i)) == 0 && mayGoNext(i, done) && fits(i, done, order)) {
        order.add(calls.get(i));
        if (search(done | (1L << i), order)) {
          return true;
        }
        order.remove(order.size() - 1);
      }
    }
    return false;
  }

  /// Whether no call still to place returned before call `i` started.
  private boolean mayGoNext(int i, long done) {
    for (int other = 0; other < calls.size(); other++) {
      if ((done & (1L << other)) == 0 && calls.get(other).end() < calls.get(i).start()) {
        return false;
      }
    }
    return true;
  }

  /// Whether call `i`, after `order`, ends one at a time as it did on its thread, with every
  /// invariant holding, and leaves a state not already searched from.
  private boolean fits(int i, long done, List<Schedule.Call> order) throws Throwable {
    var call = calls.get(i);
    var replayed = replay(order);
    var state = replayed.state();
    @Nullable String got;
    @Nullable String invariant = null;
    try {
      var outcome = Outcome.take(script, call.drawn(), state, replayed.pool());
      if (outcome.equals(call.outcome())) {
        invariant = broken(state);
        got = invariant == null ? null : "broke invariant " + Show.quoted(invariant);
      } else {
        got = outcome.shown();
      }
    } catch (AssertionError failed) {
      got = "failed: " + failed.getMessage();
    }
    if (got != null) {
      note(order, call, got, invariant);
      return false;
    }
    var key = Trace.stateOf(state);
    return key.isEmpty() || seen.add((done | (1L << i)) + " " + key.get());
  }

  /// The name of an invariant `state` breaks; else none.
  private @Nullable String broken(S state) {
    for (var invariant : script.invariants()) {
      if (!invariant.holds().holds(state)) {
        return invariant.name();
      }
    }
    return null;
  }

  private boolean endsTheSame(List<Schedule.Call> order) throws Throwable {
    if (shared.isEmpty()) {
      return true;
    }
    var ended = Trace.stateOf(replay(order).state());
    if (ended.isEmpty() || ended.equals(shared)) {
      return true;
    }
    note(order, null, ended.get(), null);
    return false;
  }

  /// A new state with the first steps taken on it, then `order`'s, one at a time, and the handles
  /// they kept.
  private Script.Drawing<S> replay(List<Schedule.Call> order) throws Throwable {
    var drawing = script.drawing();
    var state = drawing.state();
    for (var drawn : first) {
      script.takeAlone(drawn, state, drawing.pool());
    }
    for (var call : order) {
      if (++taken > BUDGET) {
        throw new IllegalStateException(
            "too many orders of the threads' steps to search: fewer threads or steps would do");
      }
      Outcome.take(script, call.drawn(), state, drawing.pool());
    }
    return drawing;
  }

  private void note(
      List<Schedule.Call> order,
      Schedule.@Nullable Call call,
      String got,
      @Nullable String invariant) {
    if (collected != null) {
      var fitted = order.stream().map(this::said).toList();
      var stopped = call == null ? got : Show.anywhere().value(shown(call)) + " → " + got;
      var tried = new Tried(fitted, stopped, call == null);
      collected.putIfAbsent(String.join(", ", fitted) + " | " + stopped, tried);
    }
    if (closest.got().isEmpty() || order.size() > closest.fitted().size()) {
      var fitted = order.stream().map(this::said).toList();
      closest = new Closest(fitted, call, got, invariant);
    }
  }

  /// `withdraw(60) → true`: a call as it ended.
  String said(Schedule.Call call) {
    return call.outcome().after(Show.anywhere().value(shown(call)));
  }

  /// The call's step as it's printed: by name, or a record step's record.
  Object shown(Schedule.Call call) {
    var step = script.step(call.drawn());
    return script.records() ? step.arguments().get(0) : step;
  }
}
