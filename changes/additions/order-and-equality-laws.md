- **`orderLaws` and `equalityLaws` check a comparator's and an `equals`'s contract.** A comparator
  that isn't a total order breaks sorting only on some inputs, and an `equals` whose `hashCode`
  disagrees loses keys in a `HashMap`. `orderLaws(domain, comparator).check()` starts a property
  over three values, `a`, `b` and `c`, whose check is `reflexive`, `antisymmetric` and
  `transitive`, and warns when comparing isn't consistent with `equals`;
  `equalityLaws(domain).check()` checks `reflexive`, `symmetric`, `transitive`, `hash` and `null`.
  `b` is drawn again from `a`'s choices one try in 4, and `c` from `b`'s, so equal values that
  aren't the same object meet often (decisions 150 and 151).
