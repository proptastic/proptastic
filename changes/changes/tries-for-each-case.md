- **Steps written as records get tries for each kind of record.** A stateful property makes 500
  tries for each step it can take, but steps drawn from a sealed type, `any(Operation.class)`,
  counted as one step however many records it permits, so such a test made 1,000 tries where the
  same steps by name made 500 each. Each case its domain picks between now counts: a sealed type's
  records, an enum's constants, `oneOf`'s parts. A test of three kinds or more makes more tries, so
  takes longer and can find a failure it missed; `.tries(…)` still wins.
