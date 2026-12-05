- **A corpus stays as committed when its elements have no `toString`.** `elements(…)` of values that
  print as Object's own toString, such as strategies or lambdas, keyed the domain by an identity
  hash that differs on every run, so `.proptastic/corpus/<property>/property.txt` showed as modified
  after each run and its entries as stale. Such a value is now keyed by its class's name, or as a
  lambda; values that print themselves are keyed as before, so no entry goes stale.
