- **Stateful testing.** `steps(Accounts::new)` names the steps that can be taken on a state, each
  with a domain for its arguments, `.when` gives a step a precondition, and `.invariant` names what
  holds after every step; `forAll(steps).check()` draws runs of them, takes them on a new state each
  try, and checks every invariant after each. A failure names the invariant that broke and the step
  after which it broke, lists the shrunk steps, and pins them with `step(name, arguments…)`. Steps
  can be records instead: `steps(start, any(Operation.class), apply)` prints and pins each as its
  record. The docs' guide is Stateful testing.
