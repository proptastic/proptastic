- **The tests of each test's own folders pass with the corpus off.** `LeftoversTest` read the
  corpus folder that `OwnFolders` sets, which it leaves unset when `PROPTASTIC_CORPUS=off`, as
  mutastic's runs of the library have it; two of its tests failed there and were left out of those
  runs. They now check the folders the library reads, and the corpus-off branch has a test of its
  own, so both come back into the mutants run.
