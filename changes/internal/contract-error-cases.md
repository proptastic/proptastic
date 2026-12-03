- **The contract has the CLI's error cases.** `errorCases` in `contract/v1.json` are the CLI's
  first captures: a command line for each kind of mistake the front door catches (a mistyped
  command or option, an option another command takes, a value an option can't take, a missing
  id or reason, words too many, a variable it can't use, no directory, no project, an edition
  that isn't released, two editions in one directory), each with its exit, its code and the
  first line of its `run-failed` event. `errorPlaces` says what `{dir}`, `{empty}`, `{rust}` and
  `{both}` stand for. proptastic-rs runs each case and holds the CLI to it.
