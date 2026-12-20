- **A failure shows the line it failed on.** AssertJ, JUnit and Truth see only values, so a
  failure said `Expected size: 2 but was: 1` without saying what was asserted. A failure now leads
  with the line of your test the assertion is on, read from its source, then the assertion's own
  message: `↳ assertThat(sorted).hasSameSizeAs(xs)   SortTest.java:20`. A chain over several
  lines reads as one, and a line too wide for the output is cut with `…`. Where the source can't be
  found under `src/`, as Gradle and Maven lay it out, nothing is added (decision 191).
