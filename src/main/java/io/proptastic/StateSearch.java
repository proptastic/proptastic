package io.proptastic;

import io.proptastic.StateGraph.Way;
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
///
/// Past 100,000 runs, a run walks on: having taken the way it was sent to take, it takes the next
/// one not yet taken from wherever that led, and so on, so a way costs about a step, not a run from
/// the start (decision 225). What's visited, in which order, is the same: a state's shortest run is
/// still the first way to it, breadth first, and a failure on a walk is left for the shortest run
/// to meet.
final class StateSearch {
  private final Places<?> places;
  private final Show show;
  private final int most;
  private final StateGraph graph;

  /// The states in the order the fewest steps reach them.
  private final List<First> order = new ArrayList<>(List.of(new First(0, 0, 0, 0, 0)));

  /// Where each state is in [#order], or -1 for one not yet in it.
  private int[] placed = {0};

  /// The shortest run to the state being gone on from.
  private Reaching from = Reaching.START;

  /// After how many runs they walk on.
  private int walksAfter = Exhaustive.MOST;

  /// Whether a run has been followed, as each is from then on.
  private boolean followed;

  /// The first run that failed on a walk past the way it was sent to take, which the shortest run
  /// to it may not fail on.
  private @Nullable TypedChoices broke;

  /// The other runs to compare, each state's first before any state's second.
  private List<Other> others = List.of();

  /// How many other runs there are, those there will never be runs to compare among them.
  private int everyOther;

  private int compared;

  /// The runs that compared.
  private int runs;

  private @Nullable At at = new Starting(false);

  /// A search that makes at most `most` runs to visit the states, then as many to compare, up to
  /// 100,000: the other runs grow far faster than the states, so a search given more to visit would
  /// spend far longer comparing.
  StateSearch(Places<?> places, Show show, int most) {
    this.places = places;
    this.show = show;
    this.most = most;
    this.graph = new StateGraph(most);
    places.finding(graph);
  }

  /// This search, its runs walking on after `runs` of them: for tests.
  StateSearch walkingAfter(int runs) {
    walksAfter = runs;
    return this;
  }

  /// How many of the other runs are kept to compare: for tests.
  int kept() {
    return others.size();
  }

  /// The most runs a search given `most` to visit the states makes, the comparing ones among them.
  static long limit(int most) {
    return (long) most + comparing(most);
  }

  private static int comparing(int most) {
    return Math.min(most, Exhaustive.MOST);
  }

  /// How a state is first reached, `steps` in: by the way `way`, which took `step`, from the state
  /// `before` it in the order.
  private record First(int state, int before, int way, int step, int steps) {}

  /// A way a run takes, and the step it takes it with, by its place in the graph's tree.
  private record Leg(Way way, int step) {}

  /// One of the other runs to a state: where the state is in the order, and the way it came by.
  private record Other(int to, Way by) {}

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

    /// The step a run one step longer took, of all it has `drawn`. A run that `ended` read a last
    /// choice saying no step follows, but at the longest there is; one whose draw was discarded
    /// stopped at the step.
    TypedChoices took(TypedChoices drawn, boolean ended) {
      int stops = ended && steps + 1 < Steps.LONGEST ? 1 : 0;
      return drawn.slice(choices.length + 1, drawn.size() - stops);
    }
  }

  /// Where the search is: what it runs next, and what it makes of how that went.
  private sealed interface At {
    long[] next(StateSearch search);

    /// The run ended at `to`, none where its draw was discarded: tells `search` to go on.
    void went(StateSearch search, TypedChoices drawn, OptionalInt to) throws Stopped;
  }

  /// No step taken: the state at the start, which a second run must reach again.
  private record Starting(boolean again) implements At {
    @Override
    public long[] next(StateSearch search) {
      return new long[0];
    }

    @Override
    public void went(StateSearch search, TypedChoices drawn, OptionalInt to) throws Stopped {
      search.started(this, to);
    }
  }

  /// Each way on from the shortest run to the state at `place` in the order.
  private record Visiting(int place) implements At {
    @Override
    public long[] next(StateSearch search) {
      var asks = search.graph.asks(search.order.get(place).state());
      return search.from.then(Objects.requireNonNull(asks));
    }

    @Override
    public void went(StateSearch search, TypedChoices drawn, OptionalInt to) throws Stopped {
      var step = search.from.took(drawn, to.isPresent());
      search.graph.took(search.order.get(place).state(), step, to.orElse(StateGraph.NOWHERE));
      search.goOn(place);
    }
  }

  /// One step more after another run to `state`, `from`, which takes the ways of `path`: the
  /// `way`th there is, `step` its choices so far, to compare with the state's own.
  @SuppressWarnings("ArrayRecordComponent")
  private record Comparing(int state, List<Leg> path, Reaching from, long[] step, int way)
      implements At {
    Comparing onTo(long[] following) {
      return new Comparing(state, path, from, following, way + 1);
    }

    @Override
    public long[] next(StateSearch search) {
      return from.then(step);
    }

    @Override
    public void went(StateSearch search, TypedChoices drawn, OptionalInt to) {
      search.alike(this, from.took(drawn, to.isPresent()), to);
    }
  }

  /// The ways of a run that didn't reach the state they led to before, `path`: the first `ways` of
  /// them are run to next, and then, where each leads where it did, the search goes on as `then`.
  private record Retracing(List<Leg> path, int ways, At then) implements At {
    @Override
    public long[] next(StateSearch search) {
      return search.along(path.subList(0, ways)).choices();
    }

    @Override
    public void went(StateSearch search, TypedChoices drawn, OptionalInt to) throws Stopped {
      search.retraced(this, to);
    }
  }

  /// The run a walk failed on, which no shorter run did, again: how the property ends.
  private record Breaking(TypedChoices broke) implements At {
    @Override
    public long[] next(StateSearch search) {
      return broke.values();
    }

    @Override
    public void went(StateSearch search, TypedChoices drawn, OptionalInt to) {}
  }

  /// Two runs to `state` that go on from it differently, run again to be shown: each with the step
  /// they differ at, none where the run can't take it. Where the first, the state's shortest, may
  /// not go on as it's said to, `longer` is the run that did.
  private record Showing(
      int state,
      List<Differing> runs,
      @Nullable Longer longer,
      Deque<long[]> left,
      List<Went> shown)
      implements At {
    static Showing of(int state, List<Differing> runs, @Nullable Longer longer) {
      var left = new ArrayDeque<long[]>();
      runs.forEach(run -> run.addTo(left));
      return new Showing(state, runs, longer, left, new ArrayList<>());
    }

    @Override
    public long[] next(StateSearch search) {
      return left.element();
    }

    @Override
    public void went(StateSearch search, TypedChoices drawn, OptionalInt to) throws Stopped {
      search.showed(this, drawn, to);
    }

    /// Whether the first run, shown, went another way than it's said to, the last of it `drawn`.
    boolean strays(TypedChoices drawn) {
      if (longer == null || shown.size() != 2) {
        return false;
      }
      var asked = runs.get(0).with();
      var ended = shown.stream().map(Went::to).toList();
      return !ended.equals(List.of(OptionalInt.of(state), longer.to()))
          || !Arrays.equals(Arrays.copyOf(drawn.values(), asked.length), asked);
    }
  }

  /// A run, and where the step it's then said to take led.
  private record Longer(Reaching run, OptionalInt to) {}

  /// A run, and the step it's to be shown taking.
  private record Differing(Reaching from, Optional<long[]> step) {
    long[] with() {
      return from.then(step.orElseThrow());
    }

    void addTo(Deque<long[]> left) {
      left.add(from.choices());
      step.map(from::then).ifPresent(left::add);
    }
  }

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
    return TypedChoices.untyped(Objects.requireNonNull(at).next(this));
  }

  /// Follows the next run where it needs to be: once it may walk on, `may` saying nothing else
  /// needs each run to take one way, and from then on, as a state's shortest run is then put
  /// together from others' steps. Whether it's followed.
  boolean follows(boolean may) {
    boolean walks = may && graph.runs() >= walksAfter;
    if (at instanceof Visiting visiting && (walks || followed)) {
      graph.follow(order.get(visiting.place()).state(), from.steps(), walks);
    } else if (at instanceof Comparing comparing && followed) {
      graph.follow(comparing.state(), comparing.from().steps(), false);
    } else {
      return false;
    }
    followed = true;
    return true;
  }

  /// The run of `drawn` didn't fail: it ended, or its draw was discarded. Chooses the next. How
  /// many ways past its first it took, each a run of its own to count.
  int went(TypedChoices drawn) throws Stopped {
    var ran = Objects.requireNonNull(at);
    var to = places.place();
    var walked = graph.ended(to.isPresent() ? null : drawn);
    if (walked != null && !walked.arrived()) {
      strayed(ran);
      return 0;
    }
    if (walked == null || walked.ways() == 0) {
      ran.went(this, drawn, to);
      return 0;
    }
    goOn(((Visiting) ran).place());
    return walked.ways() - 1;
  }

  /// The run of `drawn` failed: how many ways it took first, where it was past the way it was sent
  /// to take, so the failure is left for a shorter run to meet; 0 where it's how the property ends.
  int failed(TypedChoices drawn) throws Stopped {
    int ways = graph.failed();
    if (ways > 0) {
      broke = broke == null ? drawn : broke;
      goOn(((Visiting) Objects.requireNonNull(at)).place());
    }
    return ways;
  }

  /// Whether the next run is one that failed on a walk, and no shorter run did: made again, it's
  /// how the property ends, as it did fail, whether or not it does now.
  boolean breaking() {
    return at instanceof Breaking;
  }

  /// Ends the search before it's done, its budget spent: whether a walk failed, so that run is
  /// still to be made again.
  boolean breaks() {
    if (broke == null) {
      return false;
    }
    at = new Breaking(broke);
    return true;
  }

  /// The run of no steps, taken twice: both must end in one state.
  private void started(Starting starting, OptionalInt to) throws Stopped {
    graph.ran();
    if (to.equals(OptionalInt.of(1))) {
      throw new Stopped(
          "its state at the start isn't equal to itself",
          List.of(new Fact("one run", text(0)), new Fact("another", text(1))),
          "a run of no steps must always end in one state: give .inEveryState(…) what the next"
              + " step depends on, as a value with equals, such as a record, and start each run the"
              + " same");
    }
    if (starting.again()) {
      goOn(0);
    } else {
      at = new Starting(true);
    }
  }

  /// Goes on from the state at `place` in the order while it has ways left to take, then from the
  /// next that has, or, once there's none, to compare the other runs.
  private void goOn(int place) throws Stopped {
    int next = place;
    while (graph.asks(order.get(next).state()) == null) {
      placeFrom(next);
      next++;
      if (next == order.size()) {
        visitedAll();
        return;
      }
      if (order.get(next).steps() == Steps.LONGEST) {
        tooMany(next, Plain.format("the %,d steps a run may take", Steps.LONGEST), "");
        return;
      }
      from = along(path(next));
    }
    if (graph.spent()) {
      tooMany(next, Plain.format("%,d runs", most), "allow more with .limit(…), ");
      return;
    }
    at = new Visiting(next);
  }

  /// Compares the other runs, every state visited, unless a walk failed, as that's how it ends.
  private void visitedAll() {
    if (!breaks()) {
      findOthers();
      compare();
    }
  }

  /// Puts each state first reached from the state at `place` next in the order.
  private void placeFrom(int place) {
    int known = placed.length;
    if (known < graph.size()) {
      placed = Arrays.copyOf(placed, Math.max(graph.size(), known + (known >> 1)));
      Arrays.fill(placed, known, placed.length, -1);
    }
    var first = order.get(place);
    int state = first.state();
    int[] steps = null;
    for (int way = 0; way < graph.ways(state); way++) {
      int to = graph.leads(state, way);
      if (to == StateGraph.NOWHERE || placed[to] >= 0) {
        continue;
      }
      steps = steps == null ? graph.steps(state) : steps;
      placed[to] = order.size();
      order.add(new First(to, place, way, steps[way], first.steps() + 1));
    }
  }

  /// The ways the shortest run to the state at `place` takes.
  private List<Leg> path(int place) {
    var path = new ArrayList<Leg>();
    for (int at = place; at != 0; at = order.get(at).before()) {
      var first = order.get(at);
      path.add(new Leg(new Way(order.get(first.before()).state(), first.way()), first.step()));
    }
    java.util.Collections.reverse(path);
    return path;
  }

  /// The run that takes the ways of `path`.
  private Reaching along(List<Leg> path) {
    var run = Reaching.START;
    int size = path.stream().mapToInt(leg -> 1 + graph.choices(leg.step()).size()).sum();
    var choices = new long[size];
    int at = 0;
    for (var leg : path) {
      var step = graph.choices(leg.step());
      choices[at++] = 1;
      for (int choice = 0; choice < step.size(); choice++) {
        choices[at++] = step.value(choice);
      }
    }
    return path.isEmpty() ? run : new Reaching(choices, path.size());
  }

  private Leg leg(Way way) {
    return new Leg(way, graph.step(way));
  }

  /// It ran out of `limit` going on from the state at `place`, unless a walk failed, as that's how
  /// it ends then: what it found, each state as few steps in as the ways taken so far reach it.
  /// `more` says how to allow more of it, where that can be.
  private void tooMany(int place, String limit, String more) throws Stopped {
    if (breaks()) {
      return;
    }
    for (int next = place; next < order.size(); next++) {
      placeFrom(next);
    }
    throw new Stopped(
        limit + " didn't reach every state",
        List.of(
            new Fact("states so far", Plain.format("%,d", order.size())),
            new Fact("the furthest", steps() + " in")),
        "bound what the steps draw or how far the state can go, leave out of .inEveryState(…) what"
            + " no step depends on, "
            + more
            + "or take it off to sample runs");
  }

  /// Finds the other runs to a state: each state's first, then each state's second, and so on, as
  /// many as there could be runs for.
  private void findOthers() {
    var counts = new int[order.size()];
    eachOther((to, by) -> counts[to]++);
    everyOther = Arrays.stream(counts).sum();
    // the fewest from each state that make as many as there are runs for
    int enough = 0;
    int most = Math.min(comparing(this.most), everyOther);
    int rounds = 0;
    for (; enough < most; rounds++) {
      int round = rounds;
      enough += (int) Arrays.stream(counts).filter(count -> count > round).count();
    }
    int within = rounds;
    var seen = new int[order.size()];
    record Nth(int nth, Other other) {}
    var found = new ArrayList<Nth>(enough);
    eachOther((to, by) -> {
      if (seen[to] < within) {
        found.add(new Nth(seen[to], new Other(to, by)));
      }
      seen[to]++;
    });
    // of one state's, as they were found: no two are as many in
    found.sort(Comparator.comparingInt(Nth::nth).thenComparingInt(nth -> nth.other().to()));
    others = found.stream().map(Nth::other).toList();
  }

  /// Told of another run to a state: where the state is in the order, and the way it came by.
  private interface Found {
    void other(int to, Way by);
  }

  /// Tells `found` of each way that isn't the first to where it leads. One 50 steps in can't be
  /// gone on from.
  private void eachOther(Found found) {
    for (int place = 0; place < order.size(); place++) {
      var first = order.get(place);
      int ways = first.steps() + 1 < Steps.LONGEST ? graph.ways(first.state()) : 0;
      for (int way = 0; way < ways; way++) {
        int to = graph.leads(first.state(), way);
        if (to != StateGraph.NOWHERE && !isFirst(placed[to], place, way)) {
          found.other(placed[to], new Way(first.state(), way));
        }
      }
    }
  }

  /// Whether the state at `to` was first reached by the way `way` from the one at `place`.
  private boolean isFirst(int to, int place, int way) {
    var reached = order.get(to);
    return to != 0 && reached.before() == place && reached.way() == way;
  }

  /// Goes on to the next of the other runs, if there is one and there are runs left.
  private void compare() {
    if (compared == others.size() || runs >= comparing(most)) {
      at = null;
      return;
    }
    var other = others.get(compared);
    var path = path(placed[other.by().state()]);
    path.add(leg(other.by()));
    at = new Comparing(order.get(other.to()).state(), path, along(path), new long[0], 0);
  }

  /// One way on from another run to a state, `taken`, ended at `to`: it must be the way the first
  /// run to that state went, and the last where that was.
  private void alike(Comparing comparing, TypedChoices taken, OptionalInt to) {
    runs++;
    int state = comparing.state();
    var following = Exhaustive.next(taken);
    var way = new Way(state, comparing.way());
    var after = new Way(state, comparing.way() + 1);
    var first = graph.choices(graph.step(way)).values();
    // their bounds may differ: a bound that matters gives one run a way the other hasn't
    if (graph.leads(state, way.way()) != to.orElse(StateGraph.NOWHERE)
        || !Arrays.equals(first, taken.values())) {
      differ(way, Optional.of(first), new Differing(comparing.from(), Optional.of(taken.values())));
    } else if (graph.taken(after) != following.isPresent()) {
      var one = Optional.of(after).filter(graph::taken);
      differ(
          one.orElse(way),
          one.map(another -> graph.choices(graph.step(another)).values()),
          new Differing(comparing.from(), following));
    } else if (following.isPresent()) {
      at = comparing.onTo(following.get());
    } else {
      compared++;
      compare();
    }
  }

  /// Goes on to run two runs to a state again, to be shown: the first to it goes on by its `way`,
  /// with `step` or without it, and `another` differently.
  private void differ(Way way, Optional<long[]> step, Differing another) {
    var shortest = along(path(placed[way.state()]));
    var before = graph.before(order.stream().map(First::state).iterator(), way);
    if (before.ways().isEmpty()) {
      at = Showing.of(way.state(), List.of(new Differing(shortest, step), another), null);
      return;
    }
    var path = path(placed[before.sent()]);
    before.ways().forEach(taken -> path.add(leg(taken)));
    var longer = along(path);
    if (step.isEmpty()) {
      // nothing the shortest run draws would say whether it has the step
      at = Showing.of(way.state(), List.of(new Differing(longer, step), another), null);
      return;
    }
    int led = graph.leads(way.state(), way.way());
    var to = led == StateGraph.NOWHERE ? OptionalInt.empty() : OptionalInt.of(led);
    var runs = List.of(new Differing(shortest, step), another);
    at = Showing.of(way.state(), runs, new Longer(longer, to));
  }

  /// The run `sent` from its way didn't reach the state its ways led to: each is run to in turn, to
  /// find the first that leads elsewhere.
  private void strayed(At sent) {
    ran(sent);
    var path = sent instanceof Comparing comparing ? comparing.path() : path(placeOf(sent));
    at = new Retracing(path, 1, sent);
  }

  private static int placeOf(At sent) {
    return ((Visiting) sent).place();
  }

  /// Counts a run that took none of the ways it was for.
  private void ran(At sent) {
    if (sent instanceof Comparing) {
      runs++;
    } else {
      graph.ran();
    }
  }

  /// The first ways of a run being retraced ended at `to`: where the last of them led elsewhere
  /// before, two runs to the state before it go on differently.
  private void retraced(Retracing retracing, OptionalInt to) throws Stopped {
    ran(retracing.then());
    var last = retracing.path().get(retracing.ways() - 1);
    var way = last.way();
    if (graph.leads(way.state(), way.way()) != to.orElse(StateGraph.NOWHERE)) {
      var step = Optional.of(graph.choices(last.step()).values());
      var before = along(retracing.path().subList(0, retracing.ways() - 1));
      differ(way, step, new Differing(before, step));
    } else if (retracing.ways() < retracing.path().size()) {
      at = new Retracing(retracing.path(), retracing.ways() + 1, retracing.then());
    } else if (retracing.then() instanceof Visiting visiting) {
      // each led where it did this time, so it's sent again
      goOn(visiting.place());
    } else {
      at = runs >= comparing(most) ? null : retracing.then();
    }
  }

  /// One of the runs that show how two went on differently ended at `to`.
  private void showed(Showing showing, TypedChoices drawn, OptionalInt to) throws Stopped {
    showing.left().remove();
    showing.shown().add(new Went(places.taken(show), to));
    if (showing.strays(drawn)) {
      var longer = Objects.requireNonNull(showing.longer()).run();
      var one = new Differing(longer, showing.runs().get(0).step());
      at = Showing.of(showing.state(), List.of(one, showing.runs().get(1)), null);
      return;
    }
    if (showing.left().isEmpty()) {
      throw unlike(showing);
    }
  }

  /// Two runs to one state go on differently, each as it was shown.
  private Stopped unlike(Showing showing) {
    var shown = showing.shown().iterator();
    var said = new ArrayList<String>();
    for (var run : showing.runs()) {
      var before = shown.next().taken();
      said.add(wentOn(before, run.step().isPresent() ? shown.next() : null));
    }
    return new Stopped(
        "two runs reach one state, then go on differently",
        List.of(
            new Fact("state", text(showing.state())),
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
    int furthest = order.get(order.size() - 1).steps();
    return Plain.format("%,d %s", furthest, furthest == 1 ? "step" : "steps");
  }

  /// `theDeskKeepsItsLimit passed in every state: 90, the furthest 7 steps in`, and, where the runs
  /// for it ran out, how many of the other runs to a state were compared.
  String passed(String property) {
    return Plain.format(
        "%s passed in every state: %,d, the furthest %s in%s",
        property,
        order.size(),
        steps(),
        compared < everyOther
            ? Plain.format(" · %,d of %,d other runs to them compared", compared, everyOther)
            : "");
  }

  /// What a pass whose `budget` ran out first says it visited.
  String ranOut(String property, String budget) {
    return Plain.format(
        "proptastic: %s passed in %,d %s so far, before its budget of %s ran out%n",
        property, order.size(), order.size() == 1 ? "state" : "states", budget);
  }
}
