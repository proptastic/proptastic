- **The `rerun:` line runs the task that ran the test.** It always said `./gradlew test`, so a
  property under another task (the docs' `docsTest`, an `integrationTest`) printed a line that ran
  nothing; under Maven's Failsafe it said `test -Dtest=…`, which Failsafe doesn't run. It now names
  the Gradle task a test worker runs for, and under Failsafe says `verify -Dit.test=…`.
