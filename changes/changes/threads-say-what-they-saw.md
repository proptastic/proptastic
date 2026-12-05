- **A race's failure says what every thread saw, and every order tried.** When no order of the
  threads' steps, one at a time, gives what they saw, the failure now lists each thread's answers
  under `they saw:`, each order tried one at a time and where it stopped fitting under
  `one at a time:` (the four that got furthest, and how many more, when there are more), and which
  step began before another and ended after it: `thread 1's withdraw(1) → true began before
  thread 2's withdraw(100) and ended after it`. It showed only the closest order and one thread's
  answer. In the interleaving, a lock taken and let go with nothing between is one line,
  `locks and unlocks "account"`, and where a schedule has one lock, a column names it the first
  time only.
