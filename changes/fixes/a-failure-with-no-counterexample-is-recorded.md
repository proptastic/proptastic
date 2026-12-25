- **A property that fails with no counterexample is recorded as failed.** One that failed a health
  check, gave up, or never reached a case it had to check wrote no event, so `proptasticRun` said it
  didn't run, and blamed the build. It now writes a `property-inconclusive` event, with why and the
  whole message, and `run`, `explain` and the reports show it as a failure, `failed with no
  counterexample`, with exit status 1 (decision 218).
