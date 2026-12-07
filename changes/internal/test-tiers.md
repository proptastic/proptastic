- **The tests come in two tiers.** A unit test starts no child process, opens no network
  connection and never waits on the wall clock; it may read checked-in fixtures and write under a
  temp dir or the build directory. `just test` runs those, and `just integration` the rest, from
  `src/integrationTest/java`. A test in each module, `UnitTierTest`, follows each unit test's calls
  and fails one that can reach a process, a socket or a sleep, naming the path to it. CI and
  coverage take both tiers, and mutastic's runs take both through one `allTests` suite.
