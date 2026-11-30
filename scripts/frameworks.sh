#!/bin/sh
# Runs the failing property in each of sample-frameworks' projects, one per test framework, under
# Gradle and under Maven, against the library's jar. What each build tool prints for the failure
# is written to <project>/gradle.txt and <project>/maven.txt, which the docs page "With your test
# framework" shows: DocsTest holds each block on the page to its file.
#
#   scripts/frameworks.sh          write the files again; read the diff
#   scripts/frameworks.sh check    and fail if any of them changed
#
# A project is a build of its own, as a reader's would be. Each runs with one seed, from a clean
# directory, so no saved failure replays and the output is the same run after run.

set -eu
mode=${1:-write}
case $mode in write | check) ;; *)
  echo "usage: frameworks.sh [check]" >&2
  exit 2
  ;;
esac
root=$(cd "$(dirname "$0")/.." && pwd)
seed=0x5eed
projects="junit5 junit4 testng kotest spock kotlin main"

cd "$root"
./gradlew -q jar
version=$(./gradlew -q properties --property version | awk '/^version:/ { print $2 }')
opentest4j=$(awk -F'"' '/^opentest4j = "/ { print $2; exit }' gradle/libs.versions.toml)

# Until proptastic is on Maven Central, its jar goes into the local repository with the
# dependency a published pom would list, so both build tools resolve it as a reader's would.
pom=$(mktemp)
log=$(mktemp)
trap 'rm -f "$pom" "$log"' EXIT
cat > "$pom" << EOF
<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>io.proptastic</groupId>
  <artifactId>proptastic</artifactId>
  <version>$version</version>
  <dependencies>
    <dependency>
      <groupId>org.opentest4j</groupId>
      <artifactId>opentest4j</artifactId>
      <version>$opentest4j</version>
    </dependency>
  </dependencies>
</project>
EOF
cd sample-frameworks
./mvnw -B -q install:install-file -Dfile="$root/build/libs/proptastic-$version.jar" \
  -DpomFile="$pom"

# The lines of a log from the first that matches $2 to the last before one that matches $3,
# without trailing spaces or blank lines at the end. awk reads the patterns as strings first,
# which takes a backslash away, so a bracket is matched as [[] or []].
between() {
  awk -v from="$2" -v to="$3" '
    on && $0 ~ to { exit }
    !on && $0 ~ from { on = 1 }
    on { sub(/[ \t]+$/, ""); line[++n] = $0; if ($0 != "" && $0 != "[INFO]") last = n }
    END { for (i = 1; i <= last; i++) print line[i] }' "$1"
}

# The failure as each build tool shows it. Gradle's console: from the test's FAILED line to the
# count of tests. Maven's summary of the failures, which has no timings. A plain main has no test
# runner, so it's the uncaught exception up to its stack trace, or Maven's error.
gradle_failure() {
  if [ "$1" = main ]; then
    between "$2" '^Exception in thread' '^\tat '
  else
    between "$2" '^[^>].* FAILED$' '^[0-9]+ tests? completed'
  fi
}
maven_failure() {
  if [ "$1" = main ]; then
    between "$2" '^[[]ERROR[]] Failed to execute goal' '^[[]ERROR[]] -> [[]Help 1[]]'
  else
    between "$2" '^[[]ERROR[]] Failures:' '^[[]ERROR[]] Tests run:'
  fi
}

# The proptastic report's first line, which names the property, the tries and the seed.
header() {
  grep -m 1 -E "failed after [0-9]+ tr(y|ies) \(seed $seed\)" "$1" |
    sed -e 's/^\[ERROR\]//' -e 's/^[[:space:]]*//'
}

# Runs the build tool in $1's project, which must fail, and writes what it printed to $2.
run() {
  project=$1 shown=$2
  shift 2
  rm -rf build target .proptastic
  if PROPTASTIC_SEED=$seed "$@" > "$log" 2>&1; then
    echo "frameworks: $project passed under $1, but its property fails on purpose" >&2
    exit 1
  fi
  rm -rf build target .proptastic
  if [ "$shown" = gradle.txt ]; then
    gradle_failure "$project" "$log" > "$shown"
  else
    maven_failure "$project" "$log" > "$shown"
  fi
  if ! grep -q 'shrunk counterexample' "$shown"; then
    cat "$log" >&2
    echo "frameworks: $project printed no counterexample under $1" >&2
    exit 1
  fi
}

for project in $projects; do
  echo "frameworks: $project"
  (
    cd "$project"
    if [ "$project" = main ]; then
      run "$project" gradle.txt ./gradlew run --console=plain --max-workers=2
      run "$project" maven.txt ./mvnw -B compile exec:java
    else
      run "$project" gradle.txt ./gradlew test --console=plain --max-workers=2
      run "$project" maven.txt ./mvnw -B test
    fi
    # The same property, the same seed: the same report, whichever tool ran it.
    if [ "$(header gradle.txt)" != "$(header maven.txt)" ]; then
      echo "frameworks: $project's report differs under Gradle and Maven" >&2
      exit 1
    fi
  )
done

if [ "$mode" = check ] && [ -n "$(git status --porcelain -- '*/gradle.txt' '*/maven.txt')" ]; then
  git status --short -- '*/gradle.txt' '*/maven.txt' >&2
  git diff -- '*/gradle.txt' '*/maven.txt' >&2
  echo "frameworks: what a framework prints has changed (above): run scripts/frameworks.sh," >&2
  echo "frameworks: read the diff, and commit it with the page's blocks" >&2
  exit 1
fi
