package io.proptastic;

import io.proptastic.core.Handle;
import io.proptastic.core.InvariantBroken;
import io.proptastic.core.Pins;
import io.proptastic.core.Plain;
import io.proptastic.core.Spans;
import io.proptastic.core.Step;
import io.proptastic.core.StepFailed;
import io.proptastic.core.Trace;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/// How a stateful test's steps are drawn and taken. A try draws a [Run]: for each step, a flag
/// saying one more, the step's pick, then its arguments, so each step is a span of recorded choices
/// and shrinking deletes steps and simplifies arguments as it would anything else. Then it plays
/// the run on a new state: a step whose precondition doesn't hold, or that rejects its arguments
/// with `assume`, is skipped, its choices still read, so the steps after it keep theirs. The first
/// invariant to break, or step to fail, ends the run. Each step is as likely as another, but a
/// quarter of the runs leave some out ([Swarm]).
final class Script<S> {
  /// How likely another step is, each time: a run is 8 steps long on average, at most 50.
  private static final double ANOTHER = 7.0 / 8;

  private final Supplier<? extends S> start;
  private final List<Steps.Kind<S>> kinds;
  private final List<Steps.Invariant<S>> invariants;
  private final boolean records;
  private final Pins pins;

  /// How many steps a try picks each of its steps from: each step by its name, and each case of
  /// steps given as values.
  private final int toPickFrom;

  Script(
      Supplier<? extends S> start,
      List<Steps.Kind<S>> kinds,
      List<Steps.Invariant<S>> invariants,
      boolean records,
      Pins pins) {
    this.start = start;
    this.kinds = kinds;
    this.invariants = invariants;
    this.records = records;
    this.pins = pins;
    this.toPickFrom = records ? ((Domain<?>) kinds.get(0).domains().get(0)).cases() : kinds.size();
  }

  /// These steps, on the state `model` gives in place of the one they were written for.
  Script<S> on(Supplier<? extends S> model) {
    return new Script<>(model, kinds, invariants, records, pins);
  }

  /// One step as drawn: which step, its arguments, and whether it was drawn at all: a step drawn as
  /// the run goes whose precondition didn't hold has none.
  record Drawn(int kind, List<Object> arguments, boolean taken) {
    Drawn(int kind, List<Object> arguments) {
      this(kind, arguments, true);
    }
  }

  /// A try's steps: drawn before any is taken, the value a stateful property draws; or, when a step
  /// draws an argument from what the run has done, drawn one at a time as the run takes them, from
  /// the try's own source, so the choices are the same flag, pick and arguments in the same order.
  static final class Run {
    private final List<Drawn> steps;
    private final @Nullable Source source;

    /// Whether steps that would be drawn before any is taken are drawn as the run goes, for a
    /// search over every state to follow it.
    private final boolean ahead;

    /// Where the step taken last was drawn from, past its flag.
    private int from;

    /// Whether the flag that says stop is still to be read.
    private boolean stops;

    Run(List<Drawn> steps) {
      this.steps = List.copyOf(steps);
      this.source = null;
      this.ahead = false;
    }

    private Run(Source source, boolean ahead) {
      this.steps = new ArrayList<>();
      this.source = source;
      this.ahead = ahead;
      this.stops = ahead;
      source.swarm().start();
    }

    /// The run failed. Steps drawn ahead have read the flag that says stop before one fails, so
    /// these do too: the same choices, for the counterexample.
    private void failed() {
      if (stops && source != null && steps.size() < Steps.LONGEST) {
        source.flag(ANOTHER);
      }
    }

    /// The steps drawn so far: all of them, unless they're drawn as the run goes.
    List<Drawn> steps() {
      return List.copyOf(steps);
    }

    @Override
    public String toString() {
      return steps.size() + " steps";
    }
  }

  /// The runs: steps drawn one after another until the flag says stop, or [Steps#LONGEST].
  Domain<Run> runs() {
    if (drawsAsItGoes()) {
      return Proptastic.domain(source -> new Run(source, false));
    }
    return Proptastic.domain(source -> {
      if (source.followed()) {
        return new Run(source, true);
      }
      int steps = source.openSteps();
      var drawn = new ArrayList<Drawn>();
      while (drawn.size() < Steps.LONGEST) {
        int flag = source.mark();
        if (!source.flag(ANOTHER)) {
          break;
        }
        int step = source.open(Spans.Label.STEP, flag);
        drawn.add(draw(source));
        source.close(step);
      }
      source.close(steps);
      return new Run(drawn);
    });
  }

  /// Whether a step's argument is drawn from what the run has done, the [Handles] it kept or a
  /// domain `fromState` gives, so the steps are drawn as they're taken.
  boolean drawsAsItGoes() {
    return kinds.stream()
        .anyMatch(
            kind -> kind.domains().stream().anyMatch(argument -> !(argument instanceof Domain)));
  }

  /// One step drawn ahead: its pick, then its arguments, each from its domain.
  Drawn draw(Source source) {
    var kind = source.swarm().step(kinds.size());
    return new Drawn(kind, arguments(kind, source, null));
  }

  /// One step drawn as the run reaches it, on `state`: its pick, then, when its precondition holds,
  /// its arguments, each from its domain, a handle from the run's `pool`, or a domain the state
  /// gives. A step whose precondition doesn't hold draws no arguments: it's skipped.
  Drawn draw(Source source, S state, Pool pool) {
    var kind = source.swarm().step(kinds.size());
    var when = kinds.get(kind).when();
    if (when != null && !when.holds(state)) {
      return new Drawn(kind, List.of(), false);
    }
    return new Drawn(kind, arguments(kind, source, new Drawing<>(state, pool)));
  }

  /// A new state, and a pool for what its steps keep, for steps drawn as they're taken.
  Drawing<S> drawing() {
    return new Drawing<>(start(), new Pool());
  }

  /// Takes `drawn` on `state` alone, as a step before the threads: the step as taken, with what it
  /// kept, or none if it was skipped. Its failure is thrown as it is.
  @Nullable Step takeAlone(Drawn drawn, S state, Pool pool) throws Throwable {
    var kind = kinds.get(drawn.kind());
    var arguments = takeable(drawn, state, pool);
    if (arguments.isEmpty()) {
      return null;
    }
    pool.open();
    try {
      kind.body().take(state, arguments.get());
      return step(drawn).keeping(pool.close());
    } catch (Source.Rejected rejected) {
      pool.close();
      return null;
    } catch (Throwable thrown) {
      pool.close();
      throw thrown;
    }
  }

  /// What a step drawn as the run goes draws from: the state, and the handles the run kept.
  record Drawing<S>(S state, Pool pool) {}

  private List<Object> arguments(int kind, Source source, @Nullable Drawing<S> drawing) {
    var arguments = new ArrayList<Object>();
    if (records) {
      source.swarm().stepIsNext(toPickFrom);
    }
    for (var argument : kinds.get(kind).domains()) {
      int span = source.open(Spans.Label.ARGUMENT);
      arguments.add(drawn(argument, source, drawing));
      source.close(span);
    }
    return arguments;
  }

  @SuppressWarnings("unchecked") // a step's fromState takes the steps' own state, as .step typed it
  private Object drawn(Argument<?, ?> argument, Source source, @Nullable Drawing<S> drawing) {
    if (argument instanceof Domain<?> domain) {
      return source.draw(domain);
    }
    if (drawing == null) {
      throw new IllegalStateException("handles and fromState are drawn as a run takes its steps");
    }
    if (argument instanceof Handles<?> handles) {
      return handles.draw(source, drawing.pool());
    }
    return source.draw(((FromState<S, ?>) argument).on(drawing.state()));
  }

  /// The next step of `run`, on `state`: none once it's done.
  private @Nullable Drawn next(Run run, int at, Drawing<S> drawing) {
    var source = run.source;
    if (source == null) {
      return at < run.steps.size() ? run.steps.get(at) : null;
    }
    int flag = source.mark();
    boolean stops = run.stops;
    run.stops = false;
    if (run.steps.size() >= Steps.LONGEST || !source.flag(ANOTHER)) {
      return null;
    }
    int step = source.open(Spans.Label.STEP, flag);
    run.from = source.mark();
    var drawn = run.ahead ? draw(source) : draw(source, drawing.state(), drawing.pool());
    source.close(step);
    run.stops = stops;
    run.steps.add(drawn);
    return drawn;
  }

  /// How many steps a try picks each of its steps from: each step by its name, and each case of
  /// steps given as values.
  int stepsToPickFrom() {
    return toPickFrom;
  }

  /// A new state, as a try starts with.
  S start() {
    return start.get();
  }

  /// The step `drawn` is, as `.step` gave it.
  Steps.Kind<S> kind(Drawn drawn) {
    return kinds.get(drawn.kind());
  }

  /// The step `drawn`, as a failure prints and pins it: by name, or by the generated class of one
  /// step, `BankingStep`, for a step a step builder generated.
  Step step(Drawn drawn) {
    return new Step(kind(drawn).name(), drawn.arguments(), pins);
  }

  /// The invariants, in the order they were given.
  List<Steps.Invariant<S>> invariants() {
    return invariants;
  }

  /// Whether the steps are records, printed and pinned as themselves.
  boolean records() {
    return records;
  }

  /// The run `.example(…)` pins: each a `step(name, arguments…)`, or for record steps a record.
  Run pinned(Object... steps) {
    var drawn = new ArrayList<Drawn>();
    for (var step : steps) {
      drawn.add(records ? new Drawn(0, java.util.Arrays.asList(step)) : named(step));
    }
    return new Run(drawn);
  }

  private Drawn named(Object step) {
    if (!(step instanceof Step named)) {
      throw new IllegalArgumentException(
          "an example of these steps is step(name, arguments…), such as step(\"deposit\", \"alice\","
              + " 1L): "
              + step);
    }
    for (int kind = 0; kind < kinds.size(); kind++) {
      var known = kinds.get(kind);
      if (known.name().equals(named.name())) {
        if (known.domains().size() != named.arguments().size()) {
          throw new IllegalArgumentException(
              Plain.format(
                  "step \"%s\" takes %,d arguments, and the example gives %,d",
                  named.name(), known.domains().size(), named.arguments().size()));
        }
        return new Drawn(kind, named.arguments());
      }
    }
    throw new IllegalArgumentException(Plain.format("there's no step called \"%s\"", named.name()));
  }

  /// Takes `run`'s steps on a new state, checking every invariant at the start and after.
  void play(Run run) throws Throwable {
    play(run, new After<S>() {});
  }

  /// A check after every step taken, as a spec the steps follow makes: told when a run starts, and
  /// when it ends with no step failing.
  interface After<S> {
    default void start(S state) {}

    /// `taken` is the run's own list, which grows as it goes.
    default void step(S state, List<Step> taken) {}

    /// The run drew a step from `source`, from the choice `from` on, and took it or skipped it, so
    /// is at `state`; only where the steps are drawn as the run goes.
    default void took(S state, Source source, int from) {}

    /// The run took its last step, and none failed: a check that waited for the end makes it.
    default void end() {}
  }

  /// [#play(Run)], telling `after` of the start and of every step taken.
  void play(Run run, After<S> after) throws Throwable {
    try {
      played(run, after);
    } catch (Throwable ended) {
      if (!Source.discards(ended)) {
        run.failed();
      }
      throw ended;
    }
  }

  private void played(Run run, After<S> after) throws Throwable {
    S state = start.get();
    var pool = new Pool();
    var taken = new ArrayList<Step>();
    after.start(state);
    holds(state, taken);
    var drawing = new Drawing<>(state, pool);
    Drawn drawn;
    for (int at = 0; (drawn = next(run, at, drawing)) != null; at++) {
      var arguments = takeable(drawn, state, pool);
      if (arguments.isPresent()) {
        var kind = kinds.get(drawn.kind());
        var step = new Step(kind.name(), drawn.arguments(), pins);
        var kept = take(kind, state, arguments.get(), new Taking(step, taken, pool));
        if (kept != null) {
          taken.add(step.keeping(kept));
          checked(state, taken, after);
        }
      }
      if (run.source != null) {
        after.took(state, run.source, run.from);
      }
    }
    after.end();
  }

  /// The arguments `drawn` is taken with on `state`, each handle its value from `pool`: none when
  /// it's skipped, as it drew none, its precondition doesn't hold, or a handle isn't live.
  Optional<Object[]> takeable(Drawn drawn, S state, Pool pool) {
    var kind = kinds.get(drawn.kind());
    if (!drawn.taken() || (kind.when() != null && !kind.when().holds(state))) {
      return Optional.empty();
    }
    return pool.resolved(drawn.arguments());
  }

  /// Every check after a step was taken: `after`'s, then each invariant.
  private void checked(S state, List<Step> taken, After<S> after) {
    after.step(state, taken);
    holds(state, taken);
  }

  /// A step about to be taken: as a failure names it, the steps before it, and the run's pool.
  private record Taking(Step step, List<Step> before, Pool pool) {}

  /// Takes `taking`'s step on `state`, with `arguments`: the handles it kept, or none if an
  /// assumption skipped it. A failure in it ends the run, naming it.
  private @Nullable List<Handle> take(
      Steps.Kind<S> kind, S state, Object[] arguments, Taking taking) throws Throwable {
    taking.pool().open();
    try {
      kind.body().take(state, arguments);
      return taking.pool().close();
    } catch (Source.Rejected rejected) {
      // assume(…) on the step's arguments: as its precondition not holding, the step is skipped
      taking.pool().close();
      return null;
    } catch (Throwable thrown) {
      var kept = taking.pool().close();
      if (unwrapped(thrown)) {
        throw thrown;
      }
      var through = new ArrayList<>(taking.before());
      through.add(taking.step().keeping(kept));
      throw new StepFailed(thrown, trace(through, state));
    }
  }

  /// Each invariant, after `taken`: the first that doesn't hold ends the run.
  private void holds(S state, List<Step> taken) {
    for (var invariant : invariants) {
      if (!invariant.holds().holds(state)) {
        throw new InvariantBroken(invariant.name(), trace(taken, state));
      }
    }
  }

  private Trace trace(List<Step> taken, S state) {
    return new Trace(taken, Trace.stateOf(state), records);
  }

  /// What a step's failure isn't wrapped as: an aborted test, which the host skips, and the JVM's
  /// own errors.
  static boolean unwrapped(Throwable thrown) {
    var name = thrown.getClass().getName();
    return thrown instanceof VirtualMachineError
        || name.equals("org.opentest4j.TestAbortedException")
        || name.equals("org.junit.AssumptionViolatedException");
  }
}
