#!/bin/sh
# Whether X.Y.Z is ready to release, all at once: says so, or lists what isn't. It builds what a
# release uploads to Maven Central, into the build's own repository (build/repo), and checks it
# there, so nothing leaves this machine.
#
#   scripts/release-check.sh [--signed] X.Y.Z
#
#   - the build's version is X.Y.Z (scripts/release-prepare.sh sets it in the release commit)
#   - X.Y.Z has its changelog: the entries waiting in changes/, or its section in CHANGELOG.md
#   - the contract's release rule: nothing in the Java edition's adoption is pending for X.Y.Z or
#     earlier (node scripts/contract.mjs release java X.Y.Z)
#   - the docs the contract asks of every edition hold as Java's adoption says
#     (node scripts/docs-check.mjs java, decision 184)
#   - no side of the docs site is still coming for Java in X.Y.Z
#     (node docs/scripts/check-editions.mjs --release --edition java --version X.Y.Z)
#   - every module is published as io.proptastic:<module>, the eight RELEASING.md lists, each with
#     its jar, sources, javadoc, POM and Gradle module metadata, and the Gradle plugin's marker
#   - each POM has what Central requires: a name, a description, the URL, the licence, a
#     developer and the source control
#   - the release fits Central's file limit (checkCentralFiles), and says how many files it is
#   - with --signed, each of those files has its signature beside it (.asc), as Central refuses
#     a file without one; the build signs when ORG_GRADLE_PROJECT_signingInMemoryKey is set
#
# The release workflow runs it on the tag before anything is uploaded, and its dry run on a pull
# request that changes the release, with a key made for the run. It writes nothing tracked.
set -eu
cd "$(dirname "$0")/.."

usage() {
  sed -n '6s/^# *//p' "$0" >&2
  exit 2
}

signed=
if [ "${1:-}" = --signed ]; then
  signed=1
  shift
fi
[ "$#" -eq 1 ] || usage
version=$1
printf '%s\n' "$version" | grep -Eqx '[0-9]+\.[0-9]+\.[0-9]+' ||
  { echo "release-check: '$version' isn't a version, X.Y.Z" >&2 && exit 2; }

# What a release publishes, by artifact id: RELEASING.md lists the same.
modules='proptastic
proptastic-kotlin
proptastic-agent
proptastic-fuzz
proptastic-internet
proptastic-commands
proptastic-gradle-plugin
proptastic-maven-plugin'
marker=io.proptastic.gradle.plugin

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
problems=$tmp/problems
: > "$problems"
problem() {
  printf '%s\n' "$*" >> "$problems"
}

declared=$(sed -n 's/^version = "\([^"]*\)"$/\1/p' build.gradle.kts)
[ "$declared" = "$version" ] ||
  problem "the build's version is ${declared:-not declared}, not $version: the release commit sets it (scripts/release-prepare.sh $version)"

sh scripts/changelog.sh check --for "$version" 2> "$tmp/changelog" ||
  problem "the changelog: $(tr '\n' ' ' < "$tmp/changelog")"

node scripts/contract.mjs release java "$version" > /dev/null 2> "$tmp/contract" ||
  problem "the contract: $(tr '\n' ' ' < "$tmp/contract")"

node scripts/docs-check.mjs java > "$tmp/docs" 2>&1 ||
  problem "the docs: $(grep -e 'is implemented, but' -e 'no adoption entry' -e "don't hold" "$tmp/docs" | tr '\n' ' ')"

node docs/scripts/check-editions.mjs --release --edition java --version "$version" > "$tmp/site" 2>&1 ||
  problem "the docs site: $(grep '^check-editions:' "$tmp/site" | tr '\n' ' ')"

repo=build/repo/io/proptastic
rm -rf "$repo"
# checkCentralFiles fails the build over Central's limit, saying so.
if ! ./gradlew publishAllPublicationsToBuildRepository checkCentralFiles --console=plain \
  > "$tmp/gradle" 2>&1; then
  cat "$tmp/gradle" >&2
  problem "the build failed to publish into build/repo, or is over Central's limit: its output is above"
fi
files=$(sed -n 's/^A release uploads \([0-9]*\) files.*/\1/p' "$tmp/gradle")

# needs FILE: it's there, and signed when --signed.
needs() {
  if [ ! -f "$1" ]; then
    problem "no ${1#build/repo/}"
  elif [ -n "$signed" ] && [ ! -f "$1.asc" ]; then
    problem "no signature beside ${1#build/repo/}"
  fi
}

# Every module, and nothing else.
if [ -d "$repo" ]; then
  published=$(find "$repo" -mindepth 1 -maxdepth 1 -type d -exec basename {} \; | sort)
  expected=$(printf '%s\n%s\n' "$modules" "$marker" | sort)
  printf '%s\n' "$published" | grep -vxF "$expected" | while IFS= read -r extra; do
    [ -n "$extra" ] && problem "io.proptastic:$extra is published, but isn't one RELEASING.md lists"
  done
fi
printf '%s\n' "$modules" | while IFS= read -r module; do
  base=$repo/$module/$version/$module-$version
  for file in "$base.jar" "$base-sources.jar" "$base-javadoc.jar" "$base.pom" "$base.module"; do
    needs "$file"
  done
  pom=$base.pom
  [ -f "$pom" ] || continue
  for element in name description url license developer scm connection developerConnection; do
    grep -q "<$element>[^<]" "$pom" || grep -q "<$element>$" "$pom" ||
      problem "io.proptastic:$module's POM has no <$element>, which Central requires"
  done
  grep -q '<url>https://docs.proptastic.io</url>' "$pom" ||
    problem "io.proptastic:$module's POM doesn't give https://docs.proptastic.io as its URL"
  grep -q '<name>Apache-2.0</name>' "$pom" ||
    problem "io.proptastic:$module's POM doesn't give its licence, Apache-2.0"
done
needs "$repo/$marker/$version/$marker-$version.pom"

if [ -s "$problems" ]; then
  echo "release-check: $version isn't ready:" >&2
  sed 's/^/  - /' "$problems" >&2
  exit 1
fi
echo "release-check: $version is ready. A release uploads $files files to Maven Central."
