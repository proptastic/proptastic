#!/bin/sh
# Pins the C# edition's snippets and captures, in proptastic/proptastic-dotnet, at one commit:
# copies docs/csharp.json, which its docs project exports (every `// snippet:` region of code its
# tests compile and run, and every capture of what a property printed under `dotnet test`, held
# there to a real run), to docs/src/data/csharp/csharp.json, and writes
# docs/src/data/csharp/pin.json with the commit, its date and the copy's SHA-256. A page shows them
# with <CSharpSnippet name="…" /> and <CSharpOutput name="…" />, read from the copy;
# docs.CSharpEditionTest checks the copy is what the pin names, and that every name a page uses is
# in it.
#
# A new pin that drops a snippet or a capture a page shows is refused, so moving the pin never
# breaks a page unseen: take it off the page first.
#
#   scripts/pin-csharp.sh [<commit or branch>]   # main when not given
set -eu
cd "$(dirname "$0")/.."
ref=${1:-main}
repo=proptastic/proptastic-dotnet
path=docs/csharp.json
out=docs/src/data/csharp
commit=$(gh api "repos/$repo/commits/$ref" --jq .sha)
date=$(gh api "repos/$repo/commits/$commit" --jq .commit.committer.date)

sum() {
  if command -v sha256sum > /dev/null; then
    sha256sum "$1" | cut -d ' ' -f 1
  else
    shasum -a 256 "$1" | cut -d ' ' -f 1
  fi
}

mkdir -p "$out"
fetched=$(mktemp)
trap 'rm -f "$fetched"' EXIT
gh api -H 'Accept: application/vnd.github.raw' "repos/$repo/contents/$path?ref=$commit" > "$fetched"

# The names the pages use that the new copy hasn't got.
lost=$(node -e '
  const fs = require("node:fs");
  const path = require("node:path");
  const csharp = JSON.parse(fs.readFileSync(process.argv[1], "utf8"));
  const lost = [];
  const walk = (dir) => {
    for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
      const file = path.join(dir, entry.name);
      if (entry.isDirectory()) walk(file);
      else if (file.endsWith(".mdx")) {
        const text = fs.readFileSync(file, "utf8");
        for (const m of text.matchAll(/<CSharpSnippet\s+name="([^"]+)"/g))
          for (const name of m[1].split(/,\s*/))
            if (!(name in csharp.snippets)) lost.push(`${path.basename(file)}: snippet ${name}`);
        for (const m of text.matchAll(/<CSharpOutput\s+name="([^"]+)"/g))
          if (!(m[1] in csharp.outputs)) lost.push(`${path.basename(file)}: capture ${m[1]}`);
      }
    }
  };
  walk("docs/src/content/docs");
  console.log(lost.join("\n"));
' "$fetched")
if [ -n "$lost" ]; then
  echo "pin-csharp: the new pin drops what a page shows:" >&2
  echo "$lost" >&2
  echo "pin-csharp: take each off its page, then pin again" >&2
  exit 1
fi

cp "$fetched" "$out/csharp.json"
{
  printf '{\n  "repository": "https://github.com/%s",\n  "path": "%s",\n' "$repo" "$path"
  printf '  "commit": "%s",\n  "date": "%s",\n  "sha256": "%s"\n}\n' \
    "$commit" "$date" "$(sum "$out/csharp.json")"
} > "$out/pin.json"
echo "pin-csharp: $path at ${commit%"${commit#???????}"} ($date)"
# The C# edition has no release yet, so there's none for the docs' <NewIn> badges to read: once
# it has one, this runs scripts/released.mjs for it, as pin-swift.sh does for Swift's.
