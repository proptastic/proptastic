- **The Gradle and Maven plugins' `run` refuses a seed that isn't one before any test runs.** A seed
  copied without its `0x` failed each property on its own. It now says so once, with the command to
  run instead, as `fuzz` did.
