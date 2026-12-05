- **The Gradle plugin fuzzes.** `./gradlew proptasticFuzz -Pproptastic.for=20s` searches the
  properties as `proptastic fuzz` does and prints what it prints: on a test JDK of 24 or later, the
  plugin's own fuzz worker runs on the test task's class path and JDK with the agent,
  coverage-guided; below it, the test task runs the properties in a round with a fresh seed, and
  the first line says why the search isn't coverage-guided. `.proptastic/fuzz/` is the task's
  output (decision 102).
