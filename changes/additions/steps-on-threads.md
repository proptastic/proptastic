- **Steps on threads.** `forAll(steps).threads(2).check()` runs a stateful test's steps on two
  threads sharing one state. One thread runs at a time, and proptastic switches only at points it
  sees: before each step, and before each `lock(name)` is taken, a `ReentrantLock` it schedules.
  Each try runs every schedule with up to two preemptions, fewest first, so the bad interleaving
  is found every run and the same seed prints the same report. A run fails on a deadlock, named
  lock by lock; on a thread stuck on something proptastic doesn't schedule; on an invariant broken
  after the threads' steps; on a step's own failure; or when no order of the steps, one at a time,
  gives the answers the threads saw with `answer(…)` (linearizability). The failure shows the
  threads side by side, a column each, with the locks and answers in the order they happened, and
  pins each thread's steps with `thread(…)`.
