- **`.excluding(…)` on every domain: `integers().excluding(0)`.** It leaves out the values named,
  told apart by `equals`. Whole numbers, `elements(…)` and dates step over them by index, so none
  is drawn, nothing is thrown away and a counterexample shrinks past them (`integers().excluding(0)`
  shrinks to 1); any other domain rejects one as `filter` does, and the discard health check counts
  it. A domain left with no value is refused when it's built (decision 92).
