- **git blame looks past the google-java-format 2.0.0 reformat.** The reformat touched 181 files,
  so blame landed on it for most lines. The commit is listed in .git-blame-ignore-revs, and
  `just setup` now sets blame.ignoreRevsFile: git does not read the file on its own, and fails
  outright when the config names a missing one.
