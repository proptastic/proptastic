- **A guide to finding a deadlock.** "Finding a deadlock" starts from a desk that hangs every few
  weeks: it backs a TLA+ spec out of a move that locks two books in the order it's given them, and
  TLC's deadlock check finds the two-step trace, drawn as a timeline. The fix locks in one order,
  TLC checks it on every build, and the desk's moves run on two threads with `.threads(2)`, every
  interleaving of their locks tried: the old desk deadlocks, named lock by lock, every run, and
  the fix passes, with TLC's trace kept as a pinned example.
