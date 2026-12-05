- **A failure keeps its trace when the JIT drops it.** When the smallest input's failure came from
  HotSpot's fast throw, the report showed an exception with no message and no stack, so it no
  longer said what failed or where. It now shows the message and stack of the latest failure of
  that bug that had them, such as `ArrayIndexOutOfBoundsException: Index 12 out of bounds for
  length 10`, beside the shrunk counterexample.
