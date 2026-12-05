- **`@Internal` marks what isn't the API.** Some types are public only so proptastic's own code can
  reach them: `Points`, `Probes`, `Compares` and `Fuzzing`, which rewritten code and fuzz's worker
  call, the constructor a step builder's generated class calls, and `io.proptastic.core` but for
  `PropertyFailure`, `Step`, `FirstSteps`, `ThreadSteps` and `Handle`, which a test holds. They're
  marked `io.proptastic.Internal`, may change in any release, and the API reference leaves them
  out. Everything else public in `io.proptastic`, `io.proptastic.bounds` and
  `io.proptastic.serials` is the API.
