- **A health check warns when the same choices give another outcome, `nondeterministic`.**
  Shrinking, replay, pins and the corpus take a property's outcome to follow from its choices; a
  check that reads the clock, an identity hash code, or state an earlier try left behind breaks that
  quietly. Once the tries have passed, up to 10 of them run again from their own choices, and while
  shrinking every 10th candidate does, up to 10; another outcome prints a warning on stderr naming
  the try, what to look for and `.allow("nondeterministic", "why")`. The run passes or fails as
  before, and a seed draws the same tries. A check that collects or counts what it's given now sees
  up to 20 more calls.
