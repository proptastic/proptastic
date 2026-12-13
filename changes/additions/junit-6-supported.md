- **JUnit 6 is supported, and CI holds it there.** proptastic ran in JUnit 6 already, as it runs
  in any JUnit Jupiter, but the docs named only JUnit 5. They now say both majors are supported,
  the FAQ answers it, and each pull request runs a JUnit 6 example under Gradle and Maven, whose
  failure must read exactly as JUnit 5's.
