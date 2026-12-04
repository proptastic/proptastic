- **The Gradle plugin keeps a counterexample.** `./gradlew proptasticExample` does what
  `proptastic example` does and prints what it prints: bare, what's waiting;
  `-Pproptastic.id=c890c8808` pins it in the property's chain before the build compiles the tests,
  then the test task replays the property's examples alone and says whether it still fails;
  `-Pproptastic.propose`, `-Pproptastic.accept`, `-Pproptastic.remove` and `-Pproptastic.prune` as
  the CLI's. A pinned line that doesn't compile fails the build, and is taken out again, said after
  the build's own failure (decision 102).
