- **Every setting has an environment variable.** `PROPTASTIC_TRIES`, `PROPTASTIC_SHRINK`,
  `PROPTASTIC_REPLAY`, `PROPTASTIC_DIR`, `PROPTASTIC_CORPUS`, `PROPTASTIC_CORPUS_RECORD`,
  `PROPTASTIC_BUDGET`, `PROPTASTIC_EVENTS`, `PROPTASTIC_MUTANT` and `PROPTASTIC_CORPUS_MATRIX` join
  the five there were, each named after its system property, which still wins over it. Gradle
  passes its environment to the tests but not its `-D` properties, so under Gradle this is how a
  run changes a setting: `PROPTASTIC_TRIES=1000 ./gradlew test --rerun`.
