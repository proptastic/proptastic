- **A counterexample found at an edge shrinks to the smallest value that fails.** A failure found at
  an edge shrank only among the edges of its kind: `durations()` stopped at 23 hours where 2 hours
  and a second failed, a date at a month end, and `.edges(1600, …)` at 1600 where 400 failed. Now
  it shrinks among the edges first, then leaves them for the smallest value that fails, an edge or
  not, for every domain with edges. A failure only an edge causes, such as a leap day, still
  shrinks to the edge nearest the simplest value, 29 February 2000, now also when the leap day was
  drawn plainly rather than as an edge.
