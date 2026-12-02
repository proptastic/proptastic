- **A guide to concurrency.** "Concurrency" tests an account whose withdrawal checks and takes
  under its lock, but lets it go between: the single-threaded tests pass, and `.threads(2)` finds
  two withdrawals paid from one balance, shows the interleaving, pins it, and passes on the fix.
