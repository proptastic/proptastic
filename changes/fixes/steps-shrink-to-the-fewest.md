- **A stateful test shrinks to the fewest steps.** A counter that breaks at 15 stopped at
  `add(2), add(3), add(10)`: the gathering pass, which empties one item into the others, skipped
  a step whose kind, a choice of one, sat between its flag and its arguments. It now steps over
  such choices, and the same run shrinks to two steps.
