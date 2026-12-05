package io.proptastic;

import io.proptastic.core.HowSure;

/**
 * A stateful test's steps on several threads at once, from {@code forAll(steps).threads(2)}: {@code
 * .tries}, {@code .seed}, {@code .id} and {@code .example} as on any property, then {@code
 * .check()}.
 *
 * <p>Only one thread runs at a time; proptastic switches between them at points it sees: before
 * each step, and where a thread takes a {@link Proptastic#lock(String)}. Each try runs every
 * schedule with at most two preemptions, fewest first. It fails on a deadlock, on an invariant
 * broken after the threads' steps, on a step's own failure, and when no order of the steps, one at
 * a time on a new state, gives what the threads saw ({@link Proptastic#record(Object)}) and leaves
 * the state saying what the threads left it saying.
 *
 * @param <S> the state the threads share
 */
public final class ThreadedProperty<S> extends PropertyChain<ThreadedProperty<S>> {
  private final Threads<S> threads;

  ThreadedProperty(Threads<S> threads) {
    super(threads.runs());
    this.threads = threads;
  }

  /**
   * Each thread's steps to take, before the random tries, as a failure's {@code pin it:} line gives
   * them: {@code .example(thread(step("withdraw", 60L)), thread(step("withdraw", 60L)))}, after a
   * {@code first(…)} of the steps taken before the threads, if any. Every schedule is tried, as for
   * a drawn try.
   */
  public ThreadedProperty<S> example(Object... threads) {
    return add(this.threads.pinned(threads));
  }

  /**
   * Runs it now: throws with the shrunk steps and their interleaving if a schedule goes wrong. A
   * pass prints what it searched and checked, and how sure it is.
   */
  public void check() {
    Property1.Check<Threads.Run> run = threads::play;
    var searched = new Searched();
    int passed =
        passing(run, values -> threads.play((Threads.Run) values[0], searched))
            .counted(HowSure.Unit.THREADED_RUNS)
            .write();
    System.out.println(io.proptastic.core.Colour.painted(threads.claim(searched, passed)));
  }

  /** Steps' runs aren't values {@code .exhaustively()} has been shown to count: no hint. */
  @Override
  boolean hintsExhaustively() {
    return false;
  }
}
