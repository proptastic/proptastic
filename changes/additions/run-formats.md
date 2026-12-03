- **The contract says how `proptastic run` answers a tool or an agent.** Under `--format=jsonl`, a
  `run-started` event, each property's event, then `run-finished` with the counts, what didn't
  run, the warnings and each setting the build beat; both are new reasons of
  `proptastic.events/v1`. Under `--format=agent`, `output.agent`: the verdict first, `note:` lines,
  then each failure fenced as data with what to run, as the library's agent output and mutastic's
  are. Decision 73 says it, with the `!` line for a setting the build's own system property beat.
