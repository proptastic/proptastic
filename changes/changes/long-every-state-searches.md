- **A long search of every state is about three times faster, and holds far less.** Past 100,000
  runs, `.inEveryState(…)` has a run walk on to the next step not yet taken, in place of starting
  another: a shop of up to 100 gold, 80,601 states, takes 14 seconds and 0.9 GB, from 44 seconds and
  6.3 GB. It visits the same states, and a failure still takes the fewest steps (decision 225).
