- **`doubles()` draws `NaN` and the infinities.** Unbounded, one try in 16 is `NaN`, `Infinity` or
  `-Infinity`, where comparisons, `Math.max`, sorting and `equals` go wrong; a failure `0.0` also
  causes shrinks to it. `.finite()` leaves them out, and so does any bound. Seeded runs
  of an unbounded `doubles()` draw other values than they did.
