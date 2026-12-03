- **A saved counterexample has an id: `c4f1a2b9e`.** `c`, for counterexample, and 8 hex digits of
  the SHA-256 of the property's id and the choices it saved, so the same counterexample has the
  same id on every machine. Counterexamples are saved under `build/proptastic/counterexamples/`,
  each file holding its id as `id=`, and the `property-failed` event holds it as `id`; the CLI's
  `example ID` will pin a counterexample by it (decision 52). The id is made once, when the
  counterexample is first saved, and kept whenever the same choices are saved again, so a replay,
  a renamed test whose file moved with it, or a later form of the file never changes an id a pin
  or a proposal names (decision 67). Each line of the file ends with a line feed on every
  platform, and a file whose choices don't follow the contract's grammar is ignored.
