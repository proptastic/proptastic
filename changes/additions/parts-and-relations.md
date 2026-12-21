- **A failure leaves out what didn't matter, and says how its draws relate.** A shrunk
  counterexample is small, but small isn't relevant: `new Trade("AAPL", Side.BUY, 2441, 879756)`
  doesn't say the symbol and the side played no part. The explain phase now draws each component
  of a record and each element of a list afresh, as it draws each value, and leaves out those the
  failure holds for any of: `new Trade(_, _, 2441, 879756)`, `xs = [_, _, 0]` (decision 192). A
  named draw that follows an earlier one of its type, equal, one more, one less or negated, is said
  by it where the failure holds whatever the earlier one is: `a = 0, b = a + 1` (decision 193).
  Shrinking brings two draws drawn alike together where that still fails and is smaller, so
  `a = Integer.MAX_VALUE, b = Integer.MIN_VALUE` shrinks on to `a = 0, b = 1`; such a failure gets
  that smaller counterexample, and a new id. What a seed draws is unchanged. The pin line keeps
  every value, and `PROPTASTIC_REDRAWS=0` turns both checks off, but not the shrinking.
