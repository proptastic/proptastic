- **A build per test framework.** `sample-frameworks/` holds a Gradle and a Maven build for each
  framework the docs cover. `just frameworks` runs them against the library's jar and writes what
  each printed beside it; `DocsTest` holds the guide's blocks to those files, and a CI job fails
  when a run prints something else.
