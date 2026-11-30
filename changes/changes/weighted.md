- **`weighted(n, domain)` weighs a part of a `oneOf(…)`.** `oneOf(weighted(3, elements(BUY)),
  elements(SELL))` draws `BUY` three times in four: each part in proportion to its weight, one
  without a weight weighing 1. A failure still shrinks to the first part.
