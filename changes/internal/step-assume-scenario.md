- **A conformance scenario for `assume` in a step.** Scenario C11 pins a run whose first step
  assumes and doesn't hold: the step is skipped, the run goes on, and the failure lists the two
  steps taken. A failed step or a discarded try reports otherwise. The `pin` and `facts` masks
  now take a fact stacked under its key, as a stateful failure prints it. Rust, Swift and C#
  adopt it in their own pull requests.
