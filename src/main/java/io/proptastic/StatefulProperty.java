package io.proptastic;

import io.proptastic.core.HowSure;
import io.proptastic.core.Settings;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/// A stateful test, from `forAll(steps)`: `.tries`, `.seed`, `.id` and `.example` as on any
/// property, then `.check()`, whose check is the invariants and the steps' own assertions. Unless
/// it says, it makes 500 tries for each step it can take, and at least 1,000; on `.threads(n)`,
/// 100.
///
/// @param <S> the state the steps are taken on
public final class StatefulProperty<S> extends PropertyChain<StatefulProperty<S>> {
  private final Script<S> script;

  /// What tells one state from another, when every state is to be visited.
  private @Nullable Function<? super S, ?> state;

  /// Where this check's runs end, while it runs.
  private @Nullable Places<S> places;

  StatefulProperty(Script<S> script) {
    super(script.runs());
    this.script = script;
  }

  /// Steps to take, in order, before the random tries: each `step("deposit", "alice", 1L)`, or for
  /// record steps a record, as a failure's `pin it:` line gives them.
  ///
  /// ```java
  /// forAll(steps(ArrayList<String>::new).step("add", strings(), List::add))
  ///     .example(step("add", "a"), step("add", "b"))
  ///     .check();
  /// ```
  public StatefulProperty<S> example(Object... steps) {
    return add(script.pinned(steps));
  }

  /// Runs the steps to every state they can reach, in place of random tries, so a pass has checked
  /// them all: `.inEveryState(desk -> desk.snapshot())`. `state` gives all that the next step
  /// depends on, as a value with `equals`, such as a record, and tells one state from another. From
  /// each state it takes every step there is to take, the states fewest steps in first, so the
  /// first failure is in as few steps as any. The seed draws nothing.
  ///
  /// It's for a small model: one with more states than 100,000 runs visit, or with states past 50
  /// steps in, fails, saying how far it got. So does one whose `state` leaves out something the
  /// next step depends on, where two runs to a state are seen to go on differently.
  ///
  /// ```java
  /// // Three lamps, each on or off, and never all on: seven states.
  /// class Lamps {
  ///   private final Set<Integer> on = new HashSet<>();
  ///
  ///   void press(int lamp) {
  ///     if (!on.remove(lamp) && on.size() < 2) {
  ///       on.add(lamp);
  ///     }
  ///   }
  /// }
  ///
  /// forAll(steps(Lamps::new)
  ///         .step("press", integers().atLeast(1).atMost(3), Lamps::press)
  ///         .invariant("never all on", lamps -> lamps.on.size() < 3))
  ///     .inEveryState(lamps -> Set.copyOf(lamps.on))
  ///     .check();
  /// ```
  public StatefulProperty<S> inEveryState(Function<? super S, ?> state) {
    this.state = state;
    return this;
  }

  /// [#inEveryState(Function)] by another name: for all desks, omnistatewise.
  ///
  /// ```java
  /// class Lamp {
  ///   boolean on;
  ///
  ///   void press() {
  ///     on = !on;
  ///   }
  /// }
  ///
  /// forAll(steps(Lamp::new).step("press", Lamp::press)).omnistatewise(lamp -> lamp.on).check();
  /// ```
  public StatefulProperty<S> omnistatewise(Function<? super S, ?> state) {
    return inEveryState(state);
  }

  /// Runs it now against `spec`: after every step, the step taken must be one the spec allows from
  /// the state before it. Then the floor: every action of the spec came up, or is `.unreachable`. A
  /// pass prints what was followed.
  ///
  /// ```java
  /// class Counter {
  ///   long count;
  ///
  ///   void increment() {
  ///     count++;
  ///   }
  ///
  ///   void reset() {
  ///     count = 0;
  ///   }
  /// }
  ///
  /// forAll(steps(Counter::new)
  ///         .step("increment", Counter::increment)
  ///         .when(counter -> counter.count < 8)
  ///         .step("reset", Counter::reset))
  ///     .follows(spec(
  ///         "Counter", counter -> Map.of("i", counter.count), counter -> counter.count <= 8));
  /// ```
  public void follows(Spec<S> spec) {
    var following = spec.following(unreachable());
    Property1.Check<Script.Run> run = script::play;
    var after = visiting(following);
    var pass =
        passing(run, values -> script.play((Script.Run) values[0], after), following.later());
    following.floor(pass);
    int passed =
        pass.counted(HowSure.Unit.RUNS)
            .with("model", following.model())
            .with("outcomes", following.outcomes())
            .write();
    System.out.println(io.proptastic.core.Colour.painted(following.claim(passed)));
  }

  /// The steps on `count` threads at once, sharing one state: each try draws every thread's steps
  /// and runs them on every schedule proptastic tries, checking that the threads' answers fit some
  /// order of the steps one at a time. Before `.example`.
  ///
  /// ```java
  /// class Tickets {
  ///   private long sold;
  ///
  ///   synchronized long sell() {
  ///     return ++sold;
  ///   }
  /// }
  ///
  /// forAll(steps(Tickets::new).step("sell", tickets -> record(tickets.sell())))
  ///     .threads(2)
  ///     .check();
  /// ```
  public ThreadedProperty<S> threads(int count) {
    if (state != null) {
      throw new IllegalStateException(
          ".inEveryState(…) visits states one step at a time: take it off to run steps on threads");
    }
    return settingsTo(new ThreadedProperty<>(new Threads<>(script, count)));
  }

  /// Runs it now: throws with the shrunk steps if an invariant breaks or a step fails.
  ///
  /// ```java
  /// forAll(steps(ArrayList<String>::new)
  ///         .step("add", strings(), List::add)
  ///         .step("remove the first", list -> list.remove(0))
  ///         .when(list -> !list.isEmpty())
  ///         .invariant("as long as its stream", list -> list.size() == list.stream().count()))
  ///     .check();
  /// ```
  public void check() {
    Property1.Check<Script.Run> run = script::play;
    var after = visiting(new Script.After<S>() {});
    passing(run, values -> script.play((Script.Run) values[0], after))
        .counted(HowSure.Unit.RUNS)
        .write();
  }

  /// `after`, told as well where each run ends when every state is to be visited.
  private Script.After<S> visiting(Script.After<S> after) {
    if (state == null) {
      return after;
    }
    if (isAmbient()) {
      throw new IllegalStateException(
          ".inEveryState(…) draws nothing at random, so .ambient() has no locale or time zone to"
              + " draw: take one of them off");
    }
    places = new Places<>(state, script.records(), after);
    return places;
  }

  @Override
  @Nullable Places<?> places() {
    return places;
  }

  /// 500 tries for each step it can take, and at least 1,000 (decision 185): a bug needs its steps
  /// in an order, and the tries that takes grow with the steps there are to pick from.
  @Override
  int triesByDefault() {
    return Settings.statefulTries(script.stepsToPickFrom());
  }

  /// Steps' runs aren't values `.exhaustively()` has been shown to count: no hint.
  @Override
  boolean hintsExhaustively() {
    return false;
  }
}
