- **A Gradle plugin runs the properties with no native CLI.** `plugins { id("io.proptastic") }` sets
  each setting in `proptastic { }`, or a `-Pproptastic.<name>` over it, as its variable on every test
  task, which runs again when one changes. `./gradlew proptasticRun` runs the properties through the
  build's own test tasks and says what each found as `proptastic run` does, `-Pproptastic.only`,
  `-Pproptastic.at` and the run's other options taken as properties, and a failure's rerun line is
  `./gradlew proptasticRun -Pproptastic.only='…' -Pproptastic.seed=0x…` (decision 102).
