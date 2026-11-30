- **Install and Quickstart pages.** Install says how to add proptastic to a Gradle or Maven build
  and, until it is on Maven Central, how to build it from a clone: `just install` puts the jar in
  your local Maven repository. Quickstart runs a property on a small project, reads its failure,
  pins the input it found and fixes the code, and every run it shows is captured from a real one.
  Each step has an AssertJ tab beside JUnit's assertions, with the failure AssertJ prints.
