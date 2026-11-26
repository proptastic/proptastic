- **The build holds the code to mutastic's checks.** google-java-format through Spotless, Error
  Prone and NullAway, every compiler and javadoc warning an error, locked dependency versions and
  a branch-coverage floor, run on every pull request. Commit messages follow Conventional Commits
  and 50/72, checked by a hook and in CI; `just` has the build's verbs, and `just merge` lands a
  pull request.
