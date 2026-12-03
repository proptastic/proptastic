- **`proptastic fuzz` is coverage-guided when its worker runs.** Decision 56 now says the CLI
  starts the worker on the project's test class path with the agent adding coverage to `--cover`'s
  packages, counts branches reached over branches loaded, and runs `--workers` at once; otherwise
  it runs rounds of the build and says why on its first line. An input that hangs exits 3
  (`input-hung`). The worker keeps what a search kept in `.proptastic/fuzz/`, beside the corpus,
  so the next search of a property starts from it, even after a clean, and the report gains
  `fuzz`: its time, tries, branches, inputs kept, hangs and crashes.
