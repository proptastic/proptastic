- **`booleans()`, `elements(…)`, `oneOf(…)` and an enum's `any(…)` draw each value as often as the
  others.** `booleans()` drew `true` 53% of the time; a choice among a few values drew the last a
  little more, and among many the first four about 14% each of ten, so repeating a value was only a
  rough weight (`BUY, BUY, BUY, SELL` drew `BUY` 70%). Each is now even, and repeating a value is
  an exact weight: three in four. The first value is still the simplest, which a counterexample
  shrinks to. Seeded runs draw other values than they did.
