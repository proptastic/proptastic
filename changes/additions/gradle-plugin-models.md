- **The Gradle plugin builds the models a test follows.** `proptasticTlc` model-checks each TLA+
  spec in `models/tla` with TLC and writes the state graph a stateful test follows beside it;
  `proptasticTlcCheck`, run by `check`, fails until that graph is current; `proptasticLakeBuild`
  runs `lake build` in `models/lean` before the tests, or says how to install Lean. TLC is fetched
  at a pinned version and checksum, and set as `PROPTASTIC_TLC` on the tests (decision 103).
