- **A `dates()` written inside a `flatMap` no longer slows every try.** Each `dates()` was a new
  domain, and a domain works out its calendar edges the first time it draws, about 1.5 ms for the
  201-year window, so one built afresh on every draw paid that on every try. `dates()` is now one
  domain, worked out once, and any date domain's first draw takes a third of the time it did. What
  each seed draws is unchanged.
