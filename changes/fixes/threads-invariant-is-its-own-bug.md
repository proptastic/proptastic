- **An invariant a step breaks on threads is its own bug.** Two increments on one thread, the
  first breaking an invariant the second hid from the end state, failed as "no order of the
  threads' steps…", and shrinking kept that, as taking the second step away made it an invariant
  failure. A run where every order breaks an invariant is now keyed by that invariant, so it
  shrinks to the one step and says `invariant "…" broke after the threads' steps`.
