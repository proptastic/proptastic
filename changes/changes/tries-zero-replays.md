- **Tries 0 replays what's kept.** `PROPTASTIC_TRIES=0` runs the pinned examples, the saved
  failure and every corpus entry, and draws nothing new, as the CLI's `run --replay` asks
  (decision 53). In the `local` and `nightly` profiles, where corpus entries count among the tries,
  tries 0 ran none of them.
