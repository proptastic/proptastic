- **A step a spec doesn't allow says what it did to the spec's rules.** Under `allowed` and `did`,
  `differs reserved 15 → 30 · status[B] rejected → approved` names just the variables the code got
  wrong, amber in colour. Then, where the spec's config names INVARIANTs, which the code's state
  keeps and breaks, `keeps   invariants Within, Accounted` or `breaks  invariant Within: position <=
  Limit, with position = 110, Limit = 100`, as TLC evaluates them with the code's state as its only
  initial state. Set `PROPTASTIC_TLC` to TLC's `tla2tools.jar` for it; without it, the failure
  says the invariants weren't checked. It runs once, for the failure shown, and never for a mutant.
