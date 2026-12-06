- **Events and reports name cargo and nextest.** The `host` of a `run-started` event and of a run's
  report may now be `cargo` or `nextest`, beside `gradle` and `maven`, for the CLI's runs of a Rust
  project (decision 123). A reader that checks `host` against the schema takes them.
