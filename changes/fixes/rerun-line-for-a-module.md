- **A rerun line in a Gradle module names the wrapper and the module.** A property failing in a
  multi-project build's `:api` printed `rerun: PROPTASTIC_SEED=0x… gradle test --tests '…'`, which
  missed the wrapper at the build's root and ran `test` in every module, failing in each one where
  no test matched. It now prints
  `./gradlew :api:test --tests '…'`, to run from the root: the wrapper when the root has one, and
  the project's path as the settings file gives it, `project(":api").projectDir = file("web")` too.
