- **`.exhaustively()` runs every value of a small domain, once each.** In place of random tries, a
  property over a few values, an enum, a bounded number, a boolean, checks them all, the simplest
  first, and a pass says so: `aFeeIsNeverMoreThanALotEach passed every value, all 40`. Draws with
  more than 100,000 values are refused, and `require` is exact over every value. A random pass over
  draws with no more values than its tries says so: `this draws 40 values: .exhaustively() checks
  them all` (decision 47).
