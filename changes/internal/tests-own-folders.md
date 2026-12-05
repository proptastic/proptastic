- **Each test has folders of its own.** proptastic's tests shared `build/proptastic-test` and the
  project's `.proptastic/corpus`, so a test could replay a counterexample or corpus entry another
  test, an earlier run or a run against a mutant left there, and a setting a runner or a stopped
  test left set held for every test after it. mutastic, which turns shrinking off while it runs
  mutants, saw the tests of shrinking fail on the unchanged code and threw away what they caught.
  `OwnFolders` now gives each test fresh folders and the settings its JVM was started with;
  `LeftoversTest` plants leftovers where the tests once looked, and CI runs the tests a second
  time in the same tree and fails if any ends otherwise.
