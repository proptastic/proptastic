- **`proptasticRun` registers a property added since the last run.** A test class that calls
  `forAll` and changed since the manifest was written runs whole beside the properties chosen,
  under its source set's test task, so a new property is run and registered as `proptastic run`
  registers it, not only on a run with no manifest.
