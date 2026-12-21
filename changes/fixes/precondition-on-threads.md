- **A step on a thread checks its precondition before drawing its arguments.** Under
  `.threads(n)`, a step that draws from handles or `fromState` is drawn on the state the first
  steps left. Its precondition was checked there only for a first step, so a thread's step drew its
  arguments even where its precondition didn't hold, and a domain that relied on it could fail to
  draw. Now a thread's step whose precondition doesn't hold there draws nothing and isn't placed on
  its thread; one that is placed still has its precondition checked on each schedule. This changes
  what a seed draws on threads for such steps, so a rerun line printed before this release may
  draw a different run.
