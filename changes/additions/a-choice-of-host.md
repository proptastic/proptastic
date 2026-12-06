- **`--host` chooses the host.** Every command takes `--host=cargo` to run a Rust project on cargo
  where nextest is installed, so its doctests run, and `--host=maven` to run Maven beside a Gradle
  build, and read what it wrote: `gradle`, `maven`, `cargo` or `nextest` (decision 131). The build
  plugins leave it out, as they do `--edition`: each runs the build it's in.
