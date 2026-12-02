- **A guide to finding a deadlock.** "Finding a deadlock" starts from a desk that hangs every few
  weeks: it backs a TLA+ spec out of a move that locks two books in the order it's given them, and
  TLC's deadlock check finds the two-step trace, drawn as a timeline. The fix locks in one order,
  and TLC checks it on every build. Then proptastic runs the real desk's moves on two threads,
  steps generated from a `@StepBuilder` interface, with `.threads(2)`: it finds the deadlock on the
  old desk, names the locks each thread holds and waits for, and pins the moves with
  `thread(BookingStep.move(…))`; the fix passes, with TLC's trace pinned beside it.
