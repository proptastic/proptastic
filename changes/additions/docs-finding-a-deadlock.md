- **A guide to finding a deadlock.** "Finding a deadlock" starts from a desk that hangs every few
  weeks: it backs a TLA+ spec out of a move that locks two books in the order it's given them, and
  TLC's deadlock check finds the two-step trace, drawn as a timeline. The fix locks in one order,
  TLC checks it on every build, and a test forces TLC's interleaving on real threads: it fails on
  the old desk within two seconds, naming the locks each worker holds and waits for, and passes on
  the fix. The page says plainly that a single-threaded stateful test can't see this bug.
