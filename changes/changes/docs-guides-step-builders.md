- **The guides' stateful tests generate their steps.** The trading desk's test in "Follow a model",
  "From design to code" and "From code to design" takes its steps from `Reserve`, an interface of
  the spec's actions marked `@StepBuilder`, so its steps are named for the actions by the compiler
  and its pins are typed: `.example(ReserveStep.reserve("A"), ReserveStep.reserve("B"))`. The
  inherited desk's steps stay hand-written, since they call desk methods of other names, and
  "Stateful testing" now says when to pick which.
