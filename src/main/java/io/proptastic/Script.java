package io.proptastic;

import io.proptastic.core.InvariantBroken;
import io.proptastic.core.Plain;
import io.proptastic.core.Step;
import io.proptastic.core.StepFailed;
import io.proptastic.core.Trace;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * How a stateful test's steps are drawn and taken. A try draws a {@link Run}: for each step, a flag
 * saying one more, the step's pick, then its arguments, so each step is a span of recorded choices
 * and shrinking deletes steps and simplifies arguments as it would anything else. Then it plays the
 * run on a new state: a step whose precondition doesn't hold, or that rejects its arguments with
 * {@code assume}, is skipped, its choices still read, so the steps after it keep theirs. The first
 * invariant to break, or step to fail, ends the run.
 */
final class Script<S> {
  /** How likely another step is, each time: a run is 8 steps long on average, at most 50. */
  private static final double ANOTHER = 7.0 / 8;

  private final Supplier<? extends S> start;
  private final List<Steps.Kind<S>> kinds;
  private final List<Steps.Invariant<S>> invariants;
  private final boolean records;
  private final String pins;

  Script(
      Supplier<? extends S> start,
      List<Steps.Kind<S>> kinds,
      List<Steps.Invariant<S>> invariants,
      boolean records,
      String pins) {
    this.start = start;
    this.kinds = kinds;
    this.invariants = invariants;
    this.records = records;
    this.pins = pins;
  }

  /** One step as drawn: which step, and its arguments. */
  record Drawn(int kind, List<Object> arguments) {}

  /** A try's steps as drawn, before any is taken: the value a stateful property draws. */
  static final class Run {
    private final List<Drawn> steps;

    Run(List<Drawn> steps) {
      this.steps = List.copyOf(steps);
    }

    List<Drawn> steps() {
      return steps;
    }

    @Override
    public String toString() {
      return steps.size() + " steps";
    }
  }

  /** The runs: steps drawn one after another until the flag says stop, or {@link Steps#LONGEST}. */
  Domain<Run> runs() {
    return Proptastic.domain(
        source -> {
          var drawn = new ArrayList<Drawn>();
          while (drawn.size() < Steps.LONGEST && source.flag(ANOTHER)) {
            drawn.add(draw(source));
          }
          return new Run(drawn);
        });
  }

  /** One step: its pick, then its arguments, each from its domain. */
  Drawn draw(Source source) {
    var kind = (int) source.choice(kinds.size() - 1L);
    var arguments = new ArrayList<Object>();
    for (var domain : kinds.get(kind).domains()) {
      arguments.add(source.draw(domain));
    }
    return new Drawn(kind, arguments);
  }

  /** A new state, as a try starts with. */
  S start() {
    return start.get();
  }

  /** The step {@code drawn} is, as {@code .step} gave it. */
  Steps.Kind<S> kind(Drawn drawn) {
    return kinds.get(drawn.kind());
  }

  /**
   * The step {@code drawn}, as a failure prints and pins it: by name, or by the generated class of
   * one step, {@code BankingStep}, for steps a step builder generated.
   */
  Step step(Drawn drawn) {
    return new Step(kind(drawn).name(), drawn.arguments(), pins);
  }

  /** The invariants, in the order they were given. */
  List<Steps.Invariant<S>> invariants() {
    return invariants;
  }

  /** Whether the steps are records, printed and pinned as themselves. */
  boolean records() {
    return records;
  }

  /**
   * The run {@code .example(…)} pins: each a {@code step(name, arguments…)}, or for record steps a
   * record.
   */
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

  /** Takes {@code run}'s steps on a new state, checking every invariant at the start and after. */
  void play(Run run) throws Throwable {
    play(run, null);
  }

  /** A check after every step taken, as a spec the steps follow makes: told when a run starts. */
  interface After<S> {
    void start(S state);

    void step(S state, List<Step> taken);
  }

  /** {@link #play(Run)}, telling {@code after} of the start and of every step taken. */
  void play(Run run, @Nullable After<S> after) throws Throwable {
    S state = start.get();
    var taken = new ArrayList<Step>();
    if (after != null) {
      after.start(state);
    }
    holds(state, taken);
    for (var drawn : run.steps()) {
      var kind = kinds.get(drawn.kind());
      if (kind.when() != null && !kind.when().holds(state)) {
        continue;
      }
      var step = new Step(kind.name(), drawn.arguments(), pins);
      if (take(kind, state, step, taken)) {
        taken.add(step);
        if (after != null) {
          after.step(state, taken);
        }
        holds(state, taken);
      }
    }
  }

  /**
   * Takes {@code step} on {@code state}: whether it was taken, not skipped by an assumption. A
   * failure in it ends the run, naming it.
   */
  private boolean take(Steps.Kind<S> kind, S state, Step step, List<Step> taken) throws Throwable {
    try {
      kind.body().take(state, step.arguments().toArray());
      return true;
    } catch (Source.Rejected rejected) {
      // assume(…) on the step's arguments: as its precondition not holding, the step is skipped
      return false;
    } catch (Throwable thrown) {
      if (unwrapped(thrown)) {
        throw thrown;
      }
      var through = new ArrayList<>(taken);
      through.add(step);
      throw new StepFailed(thrown, trace(through, state));
    }
  }

  /** Each invariant, after {@code taken}: the first that doesn't hold ends the run. */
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

  /**
   * What a step's failure isn't wrapped as: an aborted test, which the host skips, and the JVM's
   * own errors.
   */
  static boolean unwrapped(Throwable thrown) {
    var name = thrown.getClass().getName();
    return thrown instanceof VirtualMachineError
        || name.equals("org.opentest4j.TestAbortedException")
        || name.equals("org.junit.AssumptionViolatedException");
  }
}
