- **Fuzz's worker, `io.proptastic:proptastic-fuzz`, for the CLI's coverage-guided fuzz.** The CLI
  starts it on the project's test class path with the agent adding coverage, and drives it over
  protocol 1: `FUZZ` runs a property's test through JUnit's Launcher with a search armed, answering
  `PROGRESS` each second, then `FOUND` with the counterexample's id, or `SEARCHED`; an input that
  hangs is written to `fuzz/hang-<hash>` and the worker ends with 3 (decision 70). `just install`
  installs it.
