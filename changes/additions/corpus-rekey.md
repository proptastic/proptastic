- **Stale corpus entries that still decode can be kept.** With `PROPTASTIC_CORPUS_REKEY=true`, a
  run writes each stale corpus entry again under the property's domains as they are now when its
  choices still decode the same: drawn in order, each under the bound it was found with, none left
  over, and no filter rejecting it. One that doesn't stays stale. `proptastic corpus --prune` sets
  it, then drops what stayed stale (decision 58).
