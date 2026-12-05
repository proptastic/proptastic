- **The Gradle plugin runs the tests again when a spec changes.** A test reads `models/tla`'s
  specs, configs and graphs as it runs, but the test task didn't list them, so a spec or a graph
  that changed left the tests up to date. They're its inputs now.
