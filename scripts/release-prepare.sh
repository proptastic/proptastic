#!/bin/sh
# The release commit, `chore(release): version X.Y.Z`, on a branch release-X.Y.Z from where you
# are (main, up to date): the version everywhere it's typed, the changelog gathered from changes/
# into CHANGELOG.md, and the release notes, release-notes/X.Y.Z.md, which you write first from
# `scripts/changelog.sh preview X.Y.Z` (RELEASING.md, "Release notes"): the one file the tree may
# have that isn't committed. It doesn't push: RELEASING.md says what comes next.
#
#   scripts/release-prepare.sh X.Y.Z
#
# The version is said in the build (build.gradle.kts, `version = "…"`), which the docs read, and
# typed where Markdown and the samples can't read it: the README and each sample's build, which
# VersionsTest holds to the build's, and the pages' copies of the samples, which DocsTest holds to
# the samples. Each of proptastic's coordinates there, and only those, moves to X.Y.Z. The first
# release makes CHANGELOG.md, with the `## Unreleased` heading that points to changes/
# (changes/README.md).
set -eu
cd "$(dirname "$0")/.."

[ "$#" -eq 1 ] || { sed -n '6s/^# *//p' "$0" >&2 && exit 2; }
version=$1
printf '%s\n' "$version" | grep -Eqx '[0-9]+\.[0-9]+\.[0-9]+' ||
  { echo "release-prepare: '$version' isn't a version, X.Y.Z" >&2 && exit 2; }
notes=release-notes/$version.md
[ -z "$(git status --porcelain -- . ":(exclude)$notes")" ] ||
  { echo "release-prepare: the tree has changes: commit or set them aside first" >&2 && exit 1; }
[ -s "$notes" ] || {
  echo "release-prepare: write $notes first, from scripts/changelog.sh preview $version" >&2
  echo "release-prepare: (RELEASING.md, \"Release notes\"): the release publishes it" >&2
  exit 1
}
branch=release-$version
if git rev-parse --verify --quiet "refs/heads/$branch" > /dev/null; then
  echo "release-prepare: $branch already exists" >&2
  exit 1
fi

old=$(sed -n 's/^version = "\([^"]*\)"$/\1/p' build.gradle.kts)
[ -n "$old" ] || { echo "release-prepare: build.gradle.kts declares no version = \"…\"" >&2 && exit 1; }

# Checked before anything is written: X.Y.Z has entries waiting, and its notes keep their rules.
sh scripts/changelog.sh check --for "$version"

git switch -q -c "$branch"

# The files that type the version: VersionsTest's, and the pages that copy the samples.
files=$( (
  echo README.md
  find sample-maven sample-frameworks \( -name build.gradle.kts -o -name pom.xml \) \
    -not -path '*/build/*' -not -path '*/target/*'
  find docs/src/content -name '*.mdx'
) | sort)
if [ "$old" != "$version" ]; then
  sed -i.bak "s/^version = \"$old\"\$/version = \"$version\"/" build.gradle.kts
  rm -f build.gradle.kts.bak
  # Coordinates as VersionsTest finds them: Gradle's group:artifact:version, Maven's
  # groupId/artifactId/version, and the samples' proptastic.version property.
  printf '%s\n' "$files" | while IFS= read -r file; do
    OLD=$old NEW=$version perl -0pi -e '
      my ($o, $n) = (quotemeta $ENV{OLD}, $ENV{NEW});
      s/(io\.proptastic:proptastic[\w-]*:)$o(?![\w.-])/${1}$n/g;
      s{(<groupId>io\.proptastic</groupId>\s*<artifactId>proptastic[\w-]*</artifactId>\s*<version>)$o(</version>)}{${1}$n$2}g;
      s{(<proptastic\.version>)$o(</proptastic\.version>)}{${1}$n$2}g;
    ' "$file"
  done
fi

if [ ! -f CHANGELOG.md ]; then
  cat > CHANGELOG.md << 'EOF'
# Changes

What changes from one release of proptastic's Java edition to the next, written as changes land.
The newest come first: the full record. A release's notes on GitHub are a few highlights, written
for it in `release-notes/`.

## Unreleased

What's merged since the last release waits in [`changes/`](changes/), one file for each entry,
until the next release gathers it here.
EOF
fi
sh scripts/changelog.sh release "$version"

# The docs' record of Java's latest release, now this one, at the tree's contract: their
# <NewIn> badges for what it brings show nothing once it merges (scripts/released.mjs).
node scripts/released.mjs java

git add -A build.gradle.kts CHANGELOG.md changes "$notes" docs/src/data/released.json $files
git commit -q -F - << EOF
chore(release): version $version

The version, $old before, set in the build and in each of proptastic's
coordinates the README, the samples and the docs' pages type; and
changes/ gathered into CHANGELOG.md's $version section by
scripts/changelog.sh release $version, the release notes its GitHub
release publishes, and the docs' record of the latest release moved to
it (scripts/release-prepare.sh).
EOF
echo "release-prepare: $branch has the release commit for $version:"
git log -1 --stat --format='  %h %s' | sed 's/^/  /'
echo "Read CHANGELOG.md's section and $notes, then (RELEASING.md, Each release):"
echo "  git push -u origin $branch"
echo "  gh pr create --base main --head $branch --title 'chore(release): version $version' --body-file <body>"
