#!/bin/sh
# Pins the CLI's declarations, docs/commands.json in proptastic/proptastic-rs, at a commit: copies
# the file as it is at that commit to docs/src/data/cli/commands.json, and writes
# docs/src/data/cli/pin.json with the commit, its date and the copy's SHA-256. The command
# reference pages are written from the copy, and docs.CliReferenceTest checks it's the file the
# pin names, as proptastic-rs pins this repository's contract.
#
#   scripts/pin-cli.sh [<commit or branch>]   # proptastic-rs main when not given
set -eu
cd "$(dirname "$0")/.."
ref=${1:-main}
repo=proptastic/proptastic-rs
path=docs/commands.json
out=docs/src/data/cli
commit=$(gh api "repos/$repo/commits/$ref" --jq .sha)
date=$(gh api "repos/$repo/commits/$commit" --jq .commit.committer.date)
gh api -H 'Accept: application/vnd.github.raw' "repos/$repo/contents/$path?ref=$commit" > "$out/commands.json"
if command -v sha256sum > /dev/null; then
  sum=$(sha256sum "$out/commands.json" | cut -d ' ' -f 1)
else
  sum=$(shasum -a 256 "$out/commands.json" | cut -d ' ' -f 1)
fi
printf '{\n  "repository": "https://github.com/%s",\n  "path": "%s",\n  "commit": "%s",\n  "date": "%s",\n  "sha256": "%s"\n}\n' \
  "$repo" "$path" "$commit" "$date" "$sum" > "$out/pin.json"
echo "pin-cli: $path at ${commit%"${commit#???????}"} ($date)"
