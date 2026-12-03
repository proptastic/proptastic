- **Rust's CLI checks the golden counterexample ids.** proptastic-rs's contract test works out
  each golden id and corpus entry name, and reads, writes back and refuses each of the choices'
  texts, through the CLI's own readers, so Rust's `goldenIds` binding (E23) is kept.
