- **A step's own code switches at most 100 times.** With the agent, a step that loops over a field
  made a switch point at every read, so one loop could widen the search past what it could finish.
  Past 100 points in one step, the rest of it runs without switching, and the pass says so with a
  `!` line (decision 74).
