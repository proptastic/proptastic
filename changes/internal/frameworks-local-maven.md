- **`just frameworks` leaves your `~/.m2` alone.** It installed the library's jars into the shared
  local Maven repository, where they could shadow a version you installed yourself, and Maven's
  wrapper and the builds' downloads went there too. It now uses `build/frameworks-maven`, for Maven
  and for Gradle's `mavenLocal()`; `scripts/install.sh` takes a repository to install into.
