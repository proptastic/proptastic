- **`proptastic doctor` says what's wrong with a project's setup.** `./gradlew proptasticDoctor` and
  `./mvnw proptastic:doctor` find test files whose properties no run had, a setting no property can
  read, a seed left in the code, properties that throw away most of what they draw, a few that take
  most of the time, and more, each with what fixes it. They read files, and build and run nothing.
  Only what's broken fails the build (decision 228).
