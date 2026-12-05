- **A release is one tag and one approval.** `.github/workflows/release.yml`, mutastic's, takes a
  pushed `vX.Y.Z`: it builds, signs and checks what ships, uploads it to Maven Central unpublished,
  and drafts the GitHub release; approving the `release` environment publishes it to Central, the
  Gradle plugin to the Plugin Portal, and the GitHub release. A pull request that changes the
  release runs it dry, signed with a key made for the run, uploading nothing. `just
  release-prepare` makes the release commit; RELEASING.md has the steps.
