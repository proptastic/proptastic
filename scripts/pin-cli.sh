#!/bin/sh
# Pins the CLI's declarations and its docs' captures, in proptastic/proptastic-rs, at one commit:
# copies docs/commands.json to docs/src/data/cli/commands.json, and each page of the CLI's own docs
# (docs/run.md, example.md, …) to docs/src/data/cli/docs/, and writes docs/src/data/cli/pin.json
# with the commit, its date, each copy's SHA-256, and the name of every capture the pages hold
# (`<!-- output: list -->` in example.md is `example/list`). The command reference pages are written
# from the declarations, and a page shows a capture with <CliOutput name="example/list" />, read
# from the copy; proptastic-rs's own tests hold each capture to a real run of the CLI.
# docs.CommandLinesTest and docs.CliOutputsTest check the copies are what the pin names. The CI
# files under sample-frameworks/ci install the command at the same commit. The command's
# installers, scripts/install.sh and scripts/install.ps1, are copied to docs/public, where
# docs.proptastic.io serves them at /install.sh and /install.ps1, and listed under "served";
# docs.InstallersTest checks the copies are what the pin names.
#
# A new pin that drops a capture the old one had is refused, so moving the pin never silently drops
# an output from a page: name each one to drop with --drop.
#
#   scripts/pin-cli.sh [<commit or branch>] [--drop example/list …]   # main when not given
set -eu
cd "$(dirname "$0")/.."
ref=main
dropped=""
while [ $# -gt 0 ]; do
  case $1 in
    --drop) dropped="$dropped $2"; shift 2 ;;
    *) ref=$1; shift ;;
  esac
done
repo=proptastic/proptastic-rs
path=docs/commands.json
pages="run example explain corpus fuzz"
installers="install.sh install.ps1"
out=docs/src/data/cli
public=docs/public
commit=$(gh api "repos/$repo/commits/$ref" --jq .sha)
date=$(gh api "repos/$repo/commits/$commit" --jq .commit.committer.date)

fetch() {
  gh api -H 'Accept: application/vnd.github.raw' "repos/$repo/contents/$1?ref=$commit" > "$2"
}

sum() {
  if command -v sha256sum > /dev/null; then
    sha256sum "$1" | cut -d ' ' -f 1
  else
    shasum -a 256 "$1" | cut -d ' ' -f 1
  fi
}

# The captures a page holds, as page/name, one a line.
captures() {
  page=$(basename "$1" .md)
  sed -n "s/^<!-- output: \([^ ]*\) -->$/$page\/\1/p" "$1"
}

# The captures the pin had before, so a new one can't drop them unseen.
before=$(sed -n 's/^    "\([a-z0-9-]*\/[a-z0-9-]*\)",\{0,1\}$/\1/p' "$out/pin.json" 2> /dev/null || true)

fetch "$path" "$out/commands.json"
mkdir -p "$out/docs"
files=""
now=""
for page in $pages; do
  fetch "docs/$page.md" "$out/docs/$page.md"
  files="$files    { \"path\": \"docs/$page.md\", \"sha256\": \"$(sum "$out/docs/$page.md")\" },
"
  now="$now$(captures "$out/docs/$page.md")
"
done

mkdir -p "$public"
served=""
for installer in $installers; do
  fetch "scripts/$installer" "$public/$installer"
  served="$served    { \"path\": \"scripts/$installer\", \"at\": \"$installer\", \"sha256\": \"$(sum "$public/$installer")\" },
"
done

lost=""
for capture in $before; do
  if ! printf '%s' "$now" | grep -qx "$capture"; then
    case " $dropped " in
      *" $capture "*) ;;
      *) lost="$lost $capture" ;;
    esac
  fi
done
if [ -n "$lost" ]; then
  git checkout -- "$out" "$public" 2> /dev/null || true
  echo "pin-cli: the new pin drops captures a page may show:$lost" >&2
  echo "pin-cli: take each off its page, then pin again with --drop for each" >&2
  exit 1
fi

{
  printf '{\n  "repository": "https://github.com/%s",\n  "path": "%s",\n' "$repo" "$path"
  printf '  "commit": "%s",\n  "date": "%s",\n  "sha256": "%s",\n' \
    "$commit" "$date" "$(sum "$out/commands.json")"
  printf '  "files": [\n%s\n  ],\n' "$(printf '%s' "$files" | sed '$ s/,$//')"
  printf '  "served": [\n%s\n  ],\n' "$(printf '%s' "$served" | sed '$ s/,$//')"
  printf '  "captures": [\n'
  printf '%s' "$now" | sed '/^$/d; s/^/    "/; s/$/",/; $ s/,$//'
  printf '  ]\n}\n'
} > "$out/pin.json"
# The CI files the docs show install the command at the pinned commit, and the pages that show
# them show them so.
for file in sample-frameworks/ci/* docs/src/content/docs/guides/fuzzing-in-ci.mdx; do
  sed "s/--rev [0-9a-f]\{40\}/--rev $commit/" "$file" > "$file.pinned" && mv "$file.pinned" "$file"
done
echo "pin-cli: $path and the docs' captures at ${commit%"${commit#???????}"} ($date)"
