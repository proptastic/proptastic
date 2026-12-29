package io.proptastic;

import io.proptastic.core.Show;
import io.proptastic.core.Step;
import io.proptastic.core.Trace;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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

  /// What the property checks as well, as a spec the steps follow.
  private final Script.After<S> also;

  /// What the test's function gave of a state.
  private record Given(@Nullable Object state) {}

  private final Map<Given, Integer> places = new HashMap<>();
  private final List<Given> states = new ArrayList<>();
  private @Nullable S state;
  private List<Step> taken = List.of();

  /// What the last run ended at: null when it didn't, or was asked for since.
  private @Nullable Given last;

  Places(Function<? super S, ?> given, boolean records, int most, Script.After<S> also) {
    this.given = given;
    this.records = records;
    this.most = most;
    this.also = also;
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
    this.taken = List.copyOf(taken);
  }

  @Override
  @SuppressWarnings("NullAway") // a run that ends has started
  public void end() {
    also.end();
    last = new Given(given.apply(state));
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
    var known = places.putIfAbsent(ended, states.size());
    if (known != null) {
      return OptionalInt.of(known);
    }
    states.add(ended);
    return OptionalInt.of(states.size() - 1);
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
