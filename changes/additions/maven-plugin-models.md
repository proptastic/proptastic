- **The Maven plugin builds the models a test follows.** `proptastic:tlc` writes each TLA+ spec's
  state graph beside it, `proptastic:tlc-check` fails at `verify` until it's current, and
  `proptastic:lake-build` runs `lake build` before the tests, or says how to install Lean. As a build
  extension, the plugin adds them where a module has models, and sets `PROPTASTIC_TLC` on Surefire
  and Failsafe to the TLC it fetches (decision 103).
