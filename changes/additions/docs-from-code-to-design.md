- **A guide from code to design.** "From code to design" starts from an inherited trading desk
  whose example tests pass, and backs a TLA+ spec out of it, choosing what to model and what to
  leave out. A stateful test shows the code follows that spec as it was written, with proptastic
  adding `last`, so TLC's breach (80 → 95 → 110) is the code's. The fix, reserve with leases, is
  tested against the design: the old desk fails, shrunk to `reserve("A"), reserve("B")`, the fixed
  one passes, and the pinned race runs on every build.
