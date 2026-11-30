- **`doubles()` draws any number in its range, both its ends, and a range like [0, 1) less often
  as `0.0`.** The "any number" third of a try's draws lay within a hair of the lower bound about a
  fifth of the time (`doubles().atLeast(-1e9).lessThan(1e9)` drew −999,999,999.99… 20%), and its
  upper end was never drawn exactly. It is now drawn evenly, each end exactly one time in 16. A
  range holding one whole number spent a third of its tries on it: `atLeast(0).lessThan(1)` drew
  `0.0` 38% of the time, and now about 6%. Seeded runs draw other values than they did.
