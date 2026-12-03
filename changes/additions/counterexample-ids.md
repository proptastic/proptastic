- **A saved counterexample has an id: `c4f1a2b9`.** `c`, for counterexample, and 8 hex digits of
  the SHA-256 of the property's id and the choices it saved, so the same counterexample has the
  same id on every machine. Counterexamples are saved under `build/proptastic/counterexamples/`,
  each file holding its id as `id=`, and the `property-failed` event holds it as `id`; the CLI's
  `example ID` will pin a counterexample by it (decision 52).
