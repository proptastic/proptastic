package io.proptastic;

import io.proptastic.core.TypedChoices;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import org.jspecify.annotations.Nullable;

/// What a search over every state has found: each state, by its place, the order it was first told
/// in, and where each way on from it leads.
///
/// A search of millions of ways keeps four bytes for each. States mostly go on alike, so their
/// ways' choices are kept once, as a tree: each step drawn stands after the one that raised to it,
/// and a state keeps the last step taken from it, which says all those before.
final class StateGraph {
  /// Where a way whose draw was discarded leads.
  static final int NOWHERE = Integer.MAX_VALUE;

  /// Set on where a way leads when the run that took it went on from there.
  private static final int WENT_ON = Integer.MIN_VALUE;

  /// How long a run may go on for, so none is much longer than a run from the start.
  private static final long LONG = TimeUnit.SECONDS.toNanos(1);

  private static final int[] NONE = {};

  /// A state's ways on.
  static final class Ways {
    /// Where each way taken so far leads, in the order `.exhaustively()` runs a draw's values.
    int[] to = NONE;

    int count;

    /// The step the last way took, by its place in the tree; 0 before any.
    int last;

    /// Whether a run that went on failed on the next way, left for a run straight to it.
    boolean left;

    /// Where the state is in the order the search goes on from them, -1 for not yet in it.
    int placed = -1;

    /// The run that took the last way went on from where it led.
    void wentOn() {
      to[count - 1] |= WENT_ON;
    }

    void add(int place) {
      if (count == to.length) {
        to = Arrays.copyOf(to, Math.max(4, count + (count >> 1)));
      }
      to[count++] = place;
    }
  }

  /// A step in the tree: its choices, and the step before it that raised to it.
  private static final class Step {
    final TypedChoices choices;
    final int before;

    /// The first step found after it, 0 for none.
    int after;

    Step(TypedChoices choices, int before) {
      this.choices = choices;
      this.before = before;
    }
  }

  /// A step after another.
  private record Fork(int before, TypedChoices choices) {}

  /// A way on from a state: the state, and which of its ways.
  record Way(int state, int way) {}

  /// The run being made: where it is, once it's reached the state it was sent to.
  private static final class Walk {
    final int sent;
    final int lead;
    final long began;

    /// Whether it may go on past the way it was sent to take.
    boolean goesOn;

    int steps;

    /// The state it's at, -1 before it's reached the one it was sent to, or where it didn't.
    int at;

    /// Where the last way it took is from, -1 for none.
    int from = -1;

    /// How many choices its steps so far drew.
    int drew;

    int ways;

    Walk(int sent, int lead, boolean goesOn, long began) {
      this.sent = sent;
      this.lead = lead;
      this.goesOn = goesOn;
      this.began = began;
      this.at = lead == 0 ? sent : -1;
    }
  }

  /// How a run that was followed went: whether it reached the state it was sent to, and how many
  /// ways it took.
  record Walked(boolean arrived, int ways) {}

  /// The ways a run took from the state it was sent to, before the one it's asked of.
  record Before(int sent, List<Way> ways) {}

  private final List<Ways> states = new ArrayList<>(List.of(new Ways()));
  private final List<Step> steps = new ArrayList<>(List.of(new Step(TypedChoices.empty(), 0)));

  /// The steps after a step but the first found.
  private final Map<Fork, Integer> forks = new HashMap<>();

  private final int most;

  /// The time, in nanoseconds.
  private final LongSupplier clock;

  /// The runs made to visit, each way a run took counted as one.
  private int runs;

  private @Nullable Walk walk;

  /// Nothing found but the state at the start, which `most` runs may go on from.
  StateGraph(int most) {
    this(most, System::nanoTime);
  }

  StateGraph(int most, LongSupplier clock) {
    this.most = most;
    this.clock = clock;
    place(0, 0);
  }

  int size() {
    return states.size();
  }

  int runs() {
    return runs;
  }

  /// Counts a run that took no way.
  void ran() {
    runs++;
  }

  /// Whether as many runs were made as there may be.
  boolean spent() {
    return runs >= most;
  }

  /// How many ways were taken from `state`.
  int ways(int state) {
    return states.get(state).count;
  }

  /// Where a way that was taken leads.
  int leads(int state, int way) {
    return states.get(state).to[way] & ~WENT_ON;
  }

  /// Where `state` is in the order the search goes on from them, or -1.
  int placed(int state) {
    return states.get(state).placed;
  }

  void place(int state, int placed) {
    states.get(state).placed = placed;
  }

  boolean taken(Way way) {
    return way.way() < ways(way.state());
  }

  /// The step each way taken from `state` took, in order.
  int[] steps(int state) {
    var ways = states.get(state);
    var taken = new int[ways.count];
    for (int way = ways.count - 1, step = ways.last; way >= 0; way--) {
      taken[way] = step;
      step = steps.get(step).before;
    }
    return taken;
  }

  /// The step a way that was taken took.
  int step(Way way) {
    var ways = states.get(way.state());
    int step = ways.last;
    for (int past = ways.count - 1; past > way.way(); past--) {
      step = steps.get(step).before;
    }
    return step;
  }

  TypedChoices choices(int step) {
    return steps.get(step).choices;
  }

  /// The choices to ask `state`'s next way for, its last way's as an odometer turns: null once
  /// every way was taken.
  long @Nullable [] asks(int state) {
    var ways = states.get(state);
    return ways.count == 0
        ? new long[0]
        : Exhaustive.next(steps.get(ways.last).choices).orElse(null);
  }

  /// The next way on from `state`, drawn as `step`, leads to `to`.
  void took(int state, TypedChoices step, int to) {
    runs++;
    while (to != NOWHERE && to >= states.size()) {
      states.add(new Ways());
    }
    var ways = states.get(state);
    ways.last = after(ways.last, step);
    ways.add(to);
    ways.left = false;
  }

  /// The step drawn as `choices` after the step `before`, added to the tree if it's new.
  private int after(int before, TypedChoices choices) {
    var step = steps.get(before);
    int added = steps.size();
    if (step.after == 0) {
      step.after = added;
    } else if (steps.get(step.after).choices.equals(choices)) {
      return step.after;
    } else {
      var found = forks.putIfAbsent(new Fork(before, choices), added);
      if (found != null) {
        return found;
      }
    }
    steps.add(new Step(choices, before));
    return added;
  }

  /// The next run is sent to `state`, `lead` steps in, and `goesOn` past the way it takes from
  /// there, or stops where it says.
  void follow(int state, int lead, boolean goesOn) {
    walk = new Walk(state, lead, goesOn, clock.getAsLong());
  }

  /// Where a run being followed is after a step: asked only where it matters.
  interface Place {
    /// The place of the state it's at if the run could end there: a new one if it's new.
    int ending();

    /// The place of the state it's at on its way to where it's sent, or -1 for a new one.
    int passing();
  }

  /// The run drew one step more, its choices those `source` drew from `from` on, past the flag that
  /// says it follows, and is at `place`: the choices to ask for its next step, where it goes on.
  /// Not once it `marked` a label, as it's then a run to count by itself.
  long @Nullable [] stepped(
      @Nullable Source source, int from, BooleanSupplier marked, Place place) {
    var walk = this.walk;
    if (walk == null) {
      return null;
    }
    walk.steps++;
    var drew = Objects.requireNonNull(source);
    walk.drew = drew.mark();
    if (walk.steps == walk.lead) {
      walk.at = place.passing() == walk.sent ? walk.sent : -1;
    }
    if (walk.steps <= walk.lead || walk.at < 0 || !walk.goesOn) {
      return null;
    }
    int to = place.ending();
    walk.from = walk.at;
    walk.at = to;
    walk.ways++;
    took(walk.from, drew.since(from), to);
    var asks = stops(walk, marked) || states.get(to).left ? null : asks(to);
    walk.goesOn = asks != null;
    if (walk.goesOn) {
      states.get(walk.from).wentOn();
    }
    return asks;
  }

  private boolean stops(Walk walk, BooleanSupplier marked) {
    return marked.getAsBoolean()
        || walk.steps == Steps.LONGEST
        || spent()
        || clock.getAsLong() - walk.began > LONG;
  }

  /// The run that was followed ended, having drawn `drawn`: how it went, or null if none was. One
  /// still to go on when it ended had its next draw discarded.
  @Nullable Walked ended(TypedChoices drawn) {
    var walk = this.walk;
    this.walk = null;
    if (walk == null) {
      return null;
    }
    if (walk.goesOn && walk.at >= 0) {
      int from = Math.min(walk.drew + 1, drawn.size());
      took(walk.at, drawn.slice(from, drawn.size()), NOWHERE);
      walk.ways++;
    }
    return new Walked(walk.at >= 0, walk.ways);
  }

  /// The run that was followed, if one was, failed: how many ways it took first. Where it took one,
  /// the one it failed on is left for a run straight to it, which takes the fewest steps.
  int failed() {
    var walk = this.walk;
    this.walk = null;
    if (walk == null || walk.from < 0) {
      return 0;
    }
    states.get(walk.at).left = true;
    var ways = states.get(walk.from);
    ways.to[ways.count - 1] &= ~WENT_ON;
    return walk.ways;
  }

  /// The ways the run that took `way` took before it, from the state it was sent to: `order` says
  /// which states runs were sent to, in turn.
  Before before(Iterator<Integer> order, Way way) {
    var taken = new int[states.size()];
    while (order.hasNext()) {
      int sent = order.next();
      while (taken[sent] < ways(sent)) {
        var run = new ArrayList<Way>();
        if (again(sent, taken, way, run)) {
          return new Before(sent, run);
        }
      }
    }
    return new Before(way.state(), List.of());
  }

  /// Adds to `run` the ways of the next run sent to `state`, each state's first `taken` having been
  /// taken before it: all of them, or those before `way`, which it then says it found.
  private boolean again(int state, int[] taken, Way way, List<Way> run) {
    int at = state;
    while (true) {
      var next = new Way(at, taken[at]);
      if (next.equals(way)) {
        return true;
      }
      taken[at]++;
      run.add(next);
      int to = states.get(at).to[next.way()];
      if ((to & WENT_ON) == 0) {
        return false;
      }
      at = to & ~WENT_ON;
    }
  }
}
