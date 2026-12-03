- **The contract has the CLI's section.** `contract/v1.json` now holds the `proptastic` CLI that
  ships with Java's 1.0, in mutastic's shape: the five commands (`run`, `fuzz`, `explain`,
  `example`, `corpus`) with their exits and options, the CLI's own variables apart from the
  library's settings, the exit codes, the error codes (mutastic's where they mean the same), the
  help layout, and the stores each command reads and writes. Decisions 45 to 56 are its rules, and
  bindings E19 to E21 each edition's hosts, pinning and fuzz's search. `ContractTest` holds the
  section together, its stores to where the library keeps them, and VOCABULARY.md to naming every
  command and option.
