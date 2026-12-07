- **A replay draws nothing new, even past a discarded corpus entry.** With `PROPTASTIC_TRIES=0`, as
  `proptastic run --replay` sets it, a corpus entry the check discarded with `assume` had its place
  taken by a random try, so a replay could run an input nobody kept. Now only the pinned examples,
  the saved counterexample and the corpus run, as decision 53 says.
