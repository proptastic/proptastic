- **Failsafe's rerun line runs no unit test first.** A property in an integration test printed
  `./mvnw verify -Dit.test='…'`, and `verify` runs every Surefire test before Failsafe's, so a
  failing unit test stopped the build before the property ran again. It now prints
  `./mvnw verify -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false -Dit.test='…'`. A pom that
  sets Surefire's `<failIfNoTests>true</failIfNoTests>` fails that line, as no unit test runs.
