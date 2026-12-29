package io.proptastic;

import io.proptastic.core.Plain;
import io.proptastic.core.Report;
import io.proptastic.core.Report.Fact;
import io.proptastic.core.Show;
import io.proptastic.core.TypedChoices;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import org.jspecify.annotations.Nullable;

/// Every state a small stateful model reaches, for `.inEveryState(…)` (decision 223): from each
/// state's shortest run, every way to take one step more, breadth first, each run taken from the
/// start. A run that ends in a state not seen before is that state's shortest. States are told
/// apart by what the test's function gives, so once they've all been visited, each further run that
/// reached a state goes one step on too: it must go on as the first did, or what the function gives
/// leaves something out.
final class StateSearch {
  private final Places<?> places;
  private final Show show;
  private final int most;
  private final List<State> states = new ArrayList<>(List.of(new State(Reaching.START)));

  /// The other runs to compare, each state's first before any state's second.
  private List<Other> others = List.of();

  private int compared;
  private int runs;
  private @Nullable At at = new Starting(false);

  /// A search that makes at most `most` runs to visit the states, then as many to compare, up to
  /// 100,000: the other runs grow far faster than the states, so a search given more to visit would
  /// spend far longer comparing.
  StateSearch(Places<?> places, Show show, int most) {
    this.places = places;
    this.show = show;
    this.most = most;
  }

  /// The most runs a search given `most` to visit the states makes, the comparing ones among them.
  static long limit(int most) {
    return (long) most + comparing(most);
  }

  private static int comparing(int most) {
    return Math.min(most, Exhaustive.MOST);
  }

  /// A run to a state: the choices up to where its steps end, and how many steps those are.
  // Never compared or hashed: a way compares its choices itself.
  @SuppressWarnings("ArrayRecordComponent")
  private record Reaching(long[] choices, int steps) {
    static final Reaching START = new Reaching(new long[0], 0);

    /// This run's choices, then one step more, `step`.
    long[] then(long[] step) {
      var all = Arrays.copyOf(choices, choices.length + 1 + step.length);
      all[choices.length] = 1;
      System.arraycopy(step, 0, all, choices.length + 1, step.length);
      return all;
    }
  }

  /// A way to take one step more: its choices, and the place it ends at, none for a draw discarded.
  @SuppressWarnings("ArrayRecordComponent")
  private record Way(long[] step, OptionalInt to) {
    /// Whether another run's step, of the same choices, went where this one did. Their bounds may
    /// differ: a bound that matters gives one run a way the other hasn't.
    boolean goesAs(Way other) {
      return to.equals(other.to) && Arrays.equals(step, other.step);
    }
  }

  /// The `way`th way on from the state at `place`: a run to where it ends.
  private record Via(int place, int way) {}

  /// A state reached: the shortest run to it, each way on from there, and the other runs to it, by
  /// the way each came, as a search keeps many.
  private static final class State {
    final Reaching first;
    final List<Way> ways = new ArrayList<>();
    final List<Via> others = new ArrayList<>();

    State(Reaching first) {
      this.first = first;
    }

    /// The shortest run to this state, then its `way`th way on.
    Reaching on(int way) {
      return new Reaching(first.then(ways.get(way).step()), first.steps() + 1);
    }
  }

  /// One of the other runs to the state at `place`.
  private record Other(int place, int which) {}

  /// Where the search is: what it runs next, and what it makes of how that went.
  private sealed interface At {
    long[] next();

    /// The run ended at `to`, none where its draw was discarded: tells `search` to go on.
    void went(StateSearch search, TypedChoices drawn, OptionalInt to) throws Stopped;
  }

  /// No step taken: the state at the start, which a second run must reach again.
  private record Starting(boolean again) implements At {
    @Override
    public long[] next() {
      return new long[0];
    }

    @Override
    public void went(StateSearch search, TypedChoices drawn, OptionalInt to) throws Stopped {
      search.started(this, to);
    }
  }

  /// One step more after the run `from` to the state at `place`, the `way`th there is, `step` its
  /// choices so far; to compare it with the ways the state's first run has, when `comparing`.
  @SuppressWarnings("ArrayRecordComponent")
  private record Onward(int place, Reaching from, long[] step, int way, boolean comparing)
      implements At {
    static Onward visiting(int place, Reaching from) {
      return new Onward(place, from, new long[0], 0, false);
    }

    static Onward comparing(int place, Reaching from) {
      return new Onward(place, from, new long[0], 0, true);
    }

    Onward onTo(long[] following) {
      return new Onward(place, from, following, way + 1, comparing);
    }

    @Override
    public long[] next() {
      return from.then(step);
    }

    @Override
    public void went(StateSearch search, TypedChoices drawn, OptionalInt to) throws Stopped {
      if (comparing) {
        search.alike(this, drawn, to);
      } else {
        search.visited(this, drawn, to);
      }
    }

    /// The run one step longer, as `drawn`. A run that `ended` read a last choice saying no step
    /// follows, but at the longest there is; one whose draw was discarded stopped at the step.
    TypedChoices took(TypedChoices drawn, boolean ended) {
      int stops = ended && from.steps() + 1 < Steps.LONGEST ? 1 : 0;
      int length = drawn.values().length - stops;
      return TypedChoices.of(
          Arrays.copyOf(drawn.values(), length), Arrays.copyOf(drawn.bounds(), length));
    }
  }

  /// Two runs to the state at `place` that go on from it differently, run again to be shown: each
  /// with the step they differ at, none where the run can't take it.
  private record Showing(int place, List<Differing> runs, Deque<long[]> left, List<Went> shown)
      implements At {
    static Showing of(int place, Differing... runs) {
      var left = new ArrayDeque<long[]>();
      for (var run : runs) {
        left.add(run.from().choices());
        run.step().map(run.from()::then).ifPresent(left::add);
      }
      return new Showing(place, List.of(runs), left, new ArrayList<>());
    }

    @Override
    public long[] next() {
      return left.element();
    }

    @Override
    public void went(StateSearch search, TypedChoices drawn, OptionalInt to) throws Stopped {
      search.showed(this, to);
    }
  }

  /// A run, and the step it's to be shown taking.
  private record Differing(Reaching from, Optional<long[]> step) {}

  /// What a run shown again took, and the place it ended at.
  private record Went(List<String> taken, OptionalInt to) {}

  /// The search can't say it visited every state: the message says why.
  static final class Stopped extends Exception {
    private static final long serialVersionUID = 1L;

    private final transient String header;
    private final transient List<Fact> facts;
    private final transient String hint;

    private Stopped(String header, List<Fact> facts, String hint) {
      super(header);
      this.header = header;
      this.facts = facts;
      this.hint = hint;
    }

    /// What the property `name` fails with, `width` wide.
    String message(String name, int width) {
      return Report.block(name + " failed: " + header, facts, List.of(hint), width);
    }
  }

  /// Whether there's nothing left to run.
  boolean done() {
    return at == null;
  }

  /// The next run's choices, while there is one.
  TypedChoices next() {
    return TypedChoices.untyped(Objects.requireNonNull(at).next());
  }

  /// The run of `drawn` didn't fail: it ended, or its draw was discarded. Chooses the next.
  void went(TypedChoices drawn) throws Stopped {
    runs++;
    Objects.requireNonNull(at).went(this, drawn, places.place());
  }

  /// The run of no steps, taken twice: both must end in one state.
  private void started(Starting starting, OptionalInt to) throws Stopped {
    if (to.equals(OptionalInt.of(1))) {
      throw new Stopped(
          "its state at the start isn't equal to itself",
          List.of(new Fact("one run", text(0)), new Fact("another", text(1))),
          "a run of no steps must always end in one state: give .inEveryState(…) what the next"
              + " step depends on, as a value with equals, such as a record, and start each run the"
              + " same");
    }
    if (starting.again()) {
      visit(0);
    } else {
      at = new Starting(true);
    }
  }

  /// Goes on from the state at `place`, or, once there's none, to compare the other runs.
  private void visit(int place) throws Stopped {
    if (place == states.size()) {
      others = toCompare();
      runs = 0;
      compare();
      return;
    }
    var first = states.get(place).first;
    if (first.steps() == Steps.LONGEST) {
      throw tooMany(Plain.format("the %,d steps a run may take", Steps.LONGEST), "");
    }
    enough();
    at = Onward.visiting(place, first);
  }

  /// Refuses to go on once its runs are spent.
  private void enough() throws Stopped {
    if (runs >= most) {
      throw tooMany(Plain.format("%,d runs", most), "allow more with .limit(…), ");
    }
  }

  /// It ran out of `limit`; `more` says how to allow more of it, where that can be.
  private Stopped tooMany(String limit, String more) {
    return new Stopped(
        limit + " didn't reach every state",
        List.of(
            new Fact("states so far", Plain.format("%,d", states.size())),
            new Fact("the furthest", steps() + " in")),
        "bound what the steps draw or how far the state can go, leave out of .inEveryState(…) what"
            + " no step depends on, "
            + more
            + "or take it off to sample runs");
  }

  /// One way on from a state's shortest run ended at `to`.
  private void visited(Onward onward, TypedChoices drawn, OptionalInt to) throws Stopped {
    var taken = onward.took(drawn, to.isPresent());
    var ways = states.get(onward.place()).ways;
    var via = new Via(onward.place(), ways.size());
    ways.add(new Way(step(onward, taken), to));
    to.ifPresent(
        place -> reached(place, via, new Reaching(taken.values(), onward.from().steps() + 1)));
    var following = following(onward, taken);
    if (following.isEmpty()) {
      visit(onward.place() + 1);
      return;
    }
    enough();
    at = onward.onTo(following.get());
  }

  /// `run`, which came by `via`, ended at `place`: the first to, or another.
  private void reached(int place, Via via, Reaching run) {
    if (place == states.size()) {
      states.add(new State(run));
    } else if (run.steps() < Steps.LONGEST) {
      states.get(place).others.add(via);
    }
  }

  /// The last step's choices of `taken`, a run one step on from `onward`'s.
  private static long[] step(Onward onward, TypedChoices taken) {
    return Arrays.copyOfRange(
        taken.values(), onward.from().choices().length + 1, taken.values().length);
  }

  /// The step after `taken`'s last, as an odometer turns: none after the last there is.
  private static Optional<long[]> following(Onward onward, TypedChoices taken) {
    int before = onward.from().choices().length + 1;
    return Exhaustive.next(
        TypedChoices.of(
            step(onward, taken),
            Arrays.copyOfRange(taken.bounds(), before, taken.bounds().length)));
  }

  /// Every state's first other run, then every state's second, and so on.
  private List<Other> toCompare() {
    var all = new ArrayList<Other>();
    for (int place = 0; place < states.size(); place++) {
      for (int which = 0; which < states.get(place).others.size(); which++) {
        all.add(new Other(place, which));
      }
    }
    all.sort(Comparator.comparingInt(Other::which));
    return all;
  }

  /// Goes on to the next of the other runs, if there is one and there are runs left.
  private void compare() {
    if (compared == others.size() || runs >= comparing(most)) {
      at = null;
      return;
    }
    var other = others.get(compared);
    var via = states.get(other.place()).others.get(other.which());
    at = Onward.comparing(other.place(), states.get(via.place()).on(via.way()));
  }

  /// One way on from another run to a state ended at `to`: it must be the way the first run to that
  /// state went, and the last where that was.
  private void alike(Onward onward, TypedChoices drawn, OptionalInt to) {
    var taken = onward.took(drawn, to.isPresent());
    var state = states.get(onward.place());
    var way = new Way(step(onward, taken), to);
    var first = state.ways.get(onward.way());
    var following = following(onward, taken);
    var after = state.ways.stream().skip(onward.way() + 1L).findFirst().map(Way::step);
    if (!first.goesAs(way)) {
      differ(onward, Optional.of(first.step()), Optional.of(way.step()));
    } else if (after.isPresent() != following.isPresent()) {
      differ(onward, after, following);
    } else if (following.isPresent()) {
      at = onward.onTo(following.get());
    } else {
      compared++;
      compare();
    }
  }

  /// Goes on to run the first run to a state and `onward`'s again, to be shown: `one` and `another`
  /// are the steps they differ at, none where a run has no such step.
  private void differ(Onward onward, Optional<long[]> one, Optional<long[]> another) {
    var place = onward.place();
    at =
        Showing.of(
            place,
            new Differing(states.get(place).first, one),
            new Differing(onward.from(), another));
  }

  /// One of the runs that show how two went on differently ended at `to`.
  private void showed(Showing showing, OptionalInt to) throws Stopped {
    showing.left().remove();
    showing.shown().add(new Went(places.taken(show), to));
    if (!showing.left().isEmpty()) {
      return;
    }
    var shown = showing.shown().iterator();
    var said = new ArrayList<String>();
    for (var run : showing.runs()) {
      var before = shown.next().taken();
      said.add(wentOn(before, run.step().isPresent() ? shown.next() : null));
    }
    throw new Stopped(
        "two runs reach one state, then go on differently",
        List.of(
            new Fact("state", text(showing.place())),
            new Fact("one run", said.get(0)),
            new Fact("another", said.get(1))),
        "the next step depends on something .inEveryState(…) leaves out: add it");
  }

  /// A run of the steps `before`, then how one step more went: `put(1), then take() → 0`.
  private String wentOn(List<String> before, @Nullable Went after) {
    return (before.isEmpty() ? "no steps" : String.join(", ", before))
        + ", then "
        + how(before, after);
  }

  private String how(List<String> before, @Nullable Went after) {
    if (after == null) {
      return "has no such step to take";
    }
    if (after.to().isEmpty()) {
      return "a step whose draw is discarded";
    }
    return after.taken().size() == before.size()
        ? "skips that step"
        : after.taken().get(after.taken().size() - 1) + " → " + text(after.to().getAsInt());
  }

  private String text(int place) {
    return places.text(place, show);
  }

  /// How many steps the furthest state is from the start: `7 steps`.
  private String steps() {
    int furthest = states.get(states.size() - 1).first.steps();
    return Plain.format("%,d %s", furthest, furthest == 1 ? "step" : "steps");
  }

  /// `theDeskKeepsItsLimit passed in every state: 90, the furthest 7 steps in`, and, where the runs
  /// for it ran out, how many of the other runs to a state were compared.
  String passed(String property) {
    return Plain.format(
        "%s passed in every state: %,d, the furthest %s in%s",
        property,
        states.size(),
        steps(),
        compared < others.size()
            ? Plain.format(" · %,d of %,d other runs to them compared", compared, others.size())
            : "");
  }

  /// What a pass whose `budget` ran out first says it visited.
  String ranOut(String property, String budget) {
    return Plain.format(
        "proptastic: %s passed in %,d %s so far, before its budget of %s ran out%n",
        property, states.size(), states.size() == 1 ? "state" : "states", budget);
  }
}
