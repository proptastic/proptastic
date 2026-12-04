- **Identifiers with a check, the `identifiers` module.** `luhnNumbers()`, `ibans()`, `isins()` and
  `isbns()` draw a body by construction and then its check digits, so every value, and every value
  a failure shrinks to, passes its check. `.mistyped()` changes one character so the check catches
  it, for a validator's other side. IBANs come from countries whose account numbers carry no check
  of their own (decision 95).
