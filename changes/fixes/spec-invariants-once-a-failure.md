- **A spec's invariants run once a failure, not once a shrink step.** Shrinking read each failing
  candidate's message to see whether it had one, and a step the spec didn't allow runs TLC for its
  `keeps` and `breaks` lines when its message is read, so a spec whose config names invariants ran
  TLC for every candidate that still failed, about 0.6 s each. The candidate's stack is read first
  now, and TLC runs once, for the failure shown, as the docs said.
