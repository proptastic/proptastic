package io.proptastic;

import io.proptastic.core.HowSure;
import java.util.function.Supplier;

/// A stateful test's steps on several threads at once, from `forAll(steps).threads(2)`: `.tries`,
/// `.seed`, `.id` and `.example` as on any property, then `.check()`.
///
/// Only one thread runs at a time; proptastic switches between them at points it sees: before each
/// step, and where a thread takes a [Proptastic#lock(String)]. Each try runs every schedule with at
/// most two preemptions, fewest first. It fails on a deadlock, on an invariant broken after the
/// threads' steps, on a step's own failure, and when no order of the steps, one at a time on a new
/// state, gives what the threads saw ([Proptastic#record(Object)]) and leaves the state saying what
/// the threads left it saying.
///
/// @param <S> the state the threads share
public final class ThreadedProperty<S> extends PropertyChain<ThreadedProperty<S>> {
  private final Threads<S> threads;

  ThreadedProperty(Threads<S> threads) {
    super(threads.runs());
    this.threads = threads;
  }

  /// Each thread's steps to take, before the random tries, as a failure's `pin it:` line gives
  /// them: `.example(thread(step("withdraw", 60L)), thread(step("withdraw", 60L)))`, after a
  /// `first(…)` of the steps taken before the threads, if any. Every schedule is tried, as for a
  /// drawn try.
  public ThreadedProperty<S> example(Object... threads) {
    return add(this.threads.pinned(threads));
  }

  /// Runs it now: throws with the shrunk steps and their interleaving if a schedule goes wrong. A
  /// pass prints what it searched and checked, and how sure it is.
  public void check() {
    run(threads);
  }

  /// Runs it now, as [#check()] does, and checks each step's answer against a model too: some order
  /// of the steps, one at a time on a state `model` gives, must end every step as it ended on the
  /// code. The model is a class of the same type as the code, plain and with no locks, as only one
  /// thread uses it. It finds what the threads can't: a step that's wrong on one thread as well.
  ///
  /// Only the steps' answers are compared with the model's, so a step has to
  /// [Proptastic#record(Object)] what it saw.
  ///
  /// ```java
  /// interface Tickets {
  ///   long sell();
  /// }
  ///
  /// class Booth implements Tickets {
  ///   private long sold;
  ///
  ///   @Override
  ///   public synchronized long sell() {
  ///     return ++sold;
  ///   }
  /// }
  ///
  /// class Tally implements Tickets {
  ///   private long sold;
  ///
  ///   @Override
  ///   public long sell() {
  ///     return ++sold;
  ///   }
  /// }
  ///
  /// forAll(steps((Supplier<Tickets>) Booth::new)
  ///         .step("sell", tickets -> record(tickets.sell())))
  ///     .threads(2)
  ///     .follows(Tally::new);
  /// ```
  public void follows(Supplier<? extends S> model) {
    run(threads.following(model));
  }

  private void run(Threads<S> threads) {
    Property1.Check<Threads.Run> run = threads::play;
    var searched = new Searched();
    var pass = passing(run, values -> threads.play((Threads.Run) values[0], searched));
    if (pass.replayed()) {
      return;
    }
    int passed = pass.counted(HowSure.Unit.THREADED_RUNS).write();
    System.out.println(io.proptastic.core.Colour.painted(threads.claim(searched, passed)));
  }

  /// Steps' runs aren't values `.exhaustively()` has been shown to count: no hint.
  @Override
  boolean hintsExhaustively() {
    return false;
  }
}
