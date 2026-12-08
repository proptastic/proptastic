- **`orderLaws` and `equalityLaws` check a comparator's and an `equals`'s contract.** A comparator
  that isn't a total order breaks sorting only on some inputs, and an `equals` whose `hashCode`
  disagrees loses keys in a `HashMap`. `orderLaws(domain, comparator).check()` starts a property
  over three values, `a`, `b` and `c`, whose check is `reflexive`, `antisymmetric` and
  `transitive`, and warns when comparing isn't consistent with `equals`;
  `equalityLaws(domain).check()` checks `reflexive`, `symmetric`, `transitive`, `hash` and `null`.
  One try in 4, `b` is drawn again from `a`'s choices, a separate value equal to `a`, which catches
  an `equals` without its own `hashCode`; one try in 4 it's drawn near `a`, one letter's case
  swapped, the next double or float along, or one of `a`'s choices moved, which catches an
  `equals` that ignores case but a `hashCode` that doesn't. `c` is drawn from `b` the same way.
  The case swap follows Unicode 16.0's letters on every JDK (decisions 150, 151 and 171).
