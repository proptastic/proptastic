- **The manifest says which task ran each property.** `properties.json` gains `task`: a Gradle
  test task's name, `test` or `docsTest`, Maven's `test` under Surefire or `verify` under Failsafe,
  so `proptastic run` runs a property under the task that runs it.
