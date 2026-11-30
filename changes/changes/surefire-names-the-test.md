- **Maven's summary line names the test, not its lambda.** Surefire builds a failure's summary from
  the frames in the test's class, so it read `SortTest.sortKeepsSize:18->lambda$sortKeepsSize$e36ab020$1:18`.
  A failure's stack now reads the check's body as the test method at the assertion's line, without
  proptastic's frames between them: `SortTest.sortKeepsSize:18 expected: <2> but was: <1>`. That
  holds for a body over several lines, for Kotlin's lambdas, and for a Spock feature's closure
  (`SortSpec.sort keeps the size:11`).
