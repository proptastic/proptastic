- **A long shrink no longer runs the same input twice.** Every 500 runs, shrinking tries two bigger
  moves, and they forgot what it had already run. The runs that wasted now go on making the
  counterexample smaller. A few counterexamples that took the whole budget end smaller, and their
  ids change (decision 220).
