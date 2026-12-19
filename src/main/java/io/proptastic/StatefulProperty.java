package io.proptastic;

import io.proptastic.core.HowSure;
import io.proptastic.core.Settings;

/**
 * A stateful test, from {@code forAll(steps)}: {@code .tries}, {@code .seed}, {@code .id} and
 * {@code .example} as on any property, then {@code .check()}, whose check is the invariants and the
 * steps' own assertions. Unless it says, it makes 500 tries for each step it can take, and at least
 * 1,000; on {@code .threads(n)}, 100.
 *
 * @param <S> the state the steps are taken on
 */
public final class StatefulProperty<S> extends PropertyChain<StatefulProperty<S>> {
  private final Script<S> script;

  StatefulProperty(Script<S> script) {
    super(script.runs());
    this.script = script;
  }

  /**
   * Steps to take, in order, before the random tries: each {@code step("deposit", "alice", 1L)}, or
   * for record steps a record, as a failure's {@code pin it:} line gives them.
   */
  public StatefulProperty<S> example(Object... steps) {
    return add(script.pinned(steps));
  }

  /**
   * Runs it now against {@code spec}: after every step, the step taken must be one the spec allows
   * from the state before it. Then the floor: every action of the spec came up, or is {@code
   * .unreachable}. A pass prints what was followed.
   */
  public void follows(Spec<S> spec) {
    var following = spec.following(unreachable());
    Property1.Check<Script.Run> run = script::play;
    var pass =
        passing(run, values -> script.play((Script.Run) values[0], following), following.later());
    following.floor(pass.again());
    int passed =
        pass.counted(HowSure.Unit.RUNS)
            .with("model", following.model())
            .with("outcomes", following.outcomes())
            .write();
    System.out.println(io.proptastic.core.Colour.painted(following.claim(passed)));
  }

  /**
   * The steps on {@code count} threads at once, sharing one state: each try draws every thread's
   * steps and runs them on every schedule proptastic tries, checking that the threads' answers fit
   * some order of the steps one at a time. Before {@code .example}.
   */
  public ThreadedProperty<S> threads(int count) {
    return settingsTo(new ThreadedProperty<>(new Threads<>(script, count)));
  }

  /** Runs it now: throws with the shrunk steps if an invariant breaks or a step fails. */
  public void check() {
    Property1.Check<Script.Run> run = script::play;
    passing(run, values -> script.play((Script.Run) values[0])).counted(HowSure.Unit.RUNS).write();
  }

  /**
   * 500 tries for each step it can take, and at least 1,000 (decision 185): a bug needs its steps
   * in an order, and the tries that takes grow with the steps there are to pick from.
   */
  @Override
  int triesByDefault() {
    return Settings.statefulTries(script.stepsToPickFrom());
  }

  /** Steps' runs aren't values {@code .exhaustively()} has been shown to count: no hint. */
  @Override
  boolean hintsExhaustively() {
    return false;
  }
}
