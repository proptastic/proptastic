- **Steps before the threads.** Each try of `.threads(n)` now takes some steps on one thread
  first, then the threads' steps: an account opened and paid into before two withdrawals race. A
  step's part is drawn before it, so shrinking moves a step that needn't overlap from its thread
  to before the threads, and a failure shows the fewest steps on threads under `first`. Its pin
  starts with `first(…)`: `.example(first(step("deposit", 100L)), thread(…), thread(…))`. Steps
  that draw handles or `fromState` now run on threads, drawn on the state the first steps leave.
