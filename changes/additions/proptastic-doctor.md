- **`proptastic doctor` says what's wrong with a project's setup.** `./gradlew proptasticDoctor` and
  `./mvnw proptastic:doctor` find test files whose properties no run had, a setting no property can
  read, a seed left in the code, properties that throw away most of what they draw, a few that take
  most of the time, and more, each with what fixes it. They read files, and build and run nothing.
  Where no property has run, it names what keeps them out: a class name Maven doesn't run, a test
  that's disabled or has no `@Test`, a tag the build leaves out, a missing `useJUnitPlatform()`, or a
  chain with no `.check(…)`. A run that passes with no property in it points there. Only what's
  broken fails the build (decision 228).
