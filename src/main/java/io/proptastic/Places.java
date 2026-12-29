package io.proptastic;

import io.proptastic.core.Show;
import io.proptastic.core.Step;
import io.proptastic.core.Trace;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/// The states runs of steps end at, for `.inEveryState(…)` (decision 223), told apart by what the
/// test's function gives of each. A state's place is its number in the order they came, from 0.
final class Places<S> implements Script.After<S> {
  private final Function<? super S, ?> given;
  private final boolean records;

  /// The most runs a search may take to visit them.
  private final int most;

  private final int walksAfter;

  /// What the property checks as well, as a spec the steps follow.
  private final Script.After<S> also;

  /// What the runs have found, which a run that's followed adds to.
  private StateGraph graph;

  /// What the test's function gave of a state.
  private record Given(@Nullable Object state) {}

  private final Map<Given, Integer> places = new HashMap<>();
  private final List<Given> states = new ArrayList<>();
  private @Nullable S state;
  private List<Step> taken = List.of();

  /// What the last run ended at: null when it didn't, or was asked for since.
  private @Nullable Given last;

  Places(
      Function<? super S, ?> given,
      boolean records,
      int most,
      int walksAfter,
      Script.After<S> also) {
    this.given = given;
    this.records = records;
    this.most = most;
    this.walksAfter = walksAfter;
    this.also = also;
    this.graph = new StateGraph(most);
  }

  @Override
  public void start(S state) {
    also.start(state);
    this.state = state;
    taken = List.of();
    last = null;
  }

  @Override
  public void step(S state, List<Step> taken) {
    also.step(state, taken);
    this.taken = taken;
  }

  @Override
  @SuppressWarnings("NullAway") // a run that ends has started
  public void end() {
    also.end();
    last = new Given(given.apply(state));
  }

  /// Tells a run that's followed that a step, drawn from `from` on, left it at `state`: it may have
  /// `source` draw one more.
  @Override
  public void took(S state, @Nullable Source source, int from) {
    var asks = graph.stepped(source, from, Runner::marked, at(state));
    if (asks != null) {
      Objects.requireNonNull(source).goOn(asks);
    }
  }

  private StateGraph.Place at(S state) {
    return new StateGraph.Place() {
      @Override
      public int ending() {
        return placeOf(new Given(given.apply(state)));
      }

      @Override
      public int passing() {
        // the run doesn't end here, so it marks nothing here
        var ends = Runner.unmarked(() -> new Given(given.apply(state)));
        return places.getOrDefault(ends, -1);
      }
    };
  }

  /// After how many runs they may each take several ways on.
  int walksAfter() {
    return walksAfter;
  }

  /// Has the runs add what they find to `graph`.
  void finding(StateGraph graph) {
    this.graph = graph;
  }

  int most() {
    return most;
  }

  /// The place of the state the last run ended at, a new one for a state not seen before; none when
  /// it didn't end, as one whose draw was discarded.
  OptionalInt place() {
    var ended = last;
    last = null;
    if (ended == null) {
      return OptionalInt.empty();
    }
    return OptionalInt.of(placeOf(ended));
  }

  private int placeOf(Given ended) {
    var known = places.putIfAbsent(ended, states.size());
    if (known != null) {
      return known;
    }
    states.add(ended);
    return states.size() - 1;
  }

  /// The state at `place`, as a failure shows it.
  String text(int place, Show show) {
    return show.value(states.get(place).state());
  }

  /// The steps the last run took, as a failure shows them.
  List<String> taken(Show show) {
    var trace = new Trace(taken, Optional.empty(), records);
    return taken.stream().map(step -> trace.said(step, show)).toList();
  }
}
