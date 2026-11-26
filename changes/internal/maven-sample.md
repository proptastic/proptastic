- **Maven runs properties in CI.** `sample-maven/` runs properties through Surefire on the JUnit
  Platform against the library's jar, on JDK 17: `just maven`. It checks the rerun line Surefire
  gets (`./mvnw test -Dtest='Class#method'`), that it selects exactly one test, and that events go
  under `target/proptastic`.
