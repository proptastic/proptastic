#!/bin/sh
# Runs the failing property in each of sample-frameworks' projects, one per test framework, under
# Gradle and under Maven, against the library's jar. What each build tool prints for the failure
# is written to <project>/gradle.txt and <project>/maven.txt, which the docs pages show: DocsTest
# holds each block on a page to its file.
#
# The quickstart project runs again for the Quickstart page's later steps: with its failure pinned
# (src/pin), which writes pinned-gradle.txt and pinned-maven.txt, and with the sort fixed as well
# (src/fix), which must pass. Its AssertJ tabs run the same steps with the property asserted with
# AssertJ (src/assertj, then src/assertj-pin), writing assertj-*.txt and pinned-assertj-*.txt.
#
#   scripts/frameworks.sh          write the files again; read the diff
#   scripts/frameworks.sh check    and fail if any of them changed
#
# Then a test two classes inherit (inherited/), which must be a property of each class.
#
# A project is a build of its own, as a reader's would be. Each runs with one seed, from a clean
# directory, so no saved counterexample replays and the output is the same run after run.

set -eu
mode=${1:-write}
case $mode in write | check) ;; *)
  echo "usage: frameworks.sh [check]" >&2
  exit 2
  ;;
esac
root=$(cd "$(dirname "$0")/.." && pwd)
seed=0x5eed
projects="quickstart junit5 junit6 junit4 testng kotest spock kotlin main"

# The jar built from this clone goes into a local repository, ahead of Maven Central's, so the
# pages show what the code beside them prints, and both build tools resolve it as a reader's would. The repository is the build's own, build/frameworks-maven,
# not your ~/.m2: Maven's wrapper keeps its download there too (MAVEN_USER_HOME), Maven reads
# the repository from -Dmaven.repo.local, and Gradle's mavenLocal() from the same property, so a
# check leaves ~/.m2 as it was, and a jar it installed can't shadow one you installed yourself.
maven=$root/build/frameworks-maven
repository=$maven/repository
export MAVEN_USER_HOME="$maven"
mkdir -p "$repository"
sh "$root/scripts/install.sh" "$repository"
cd "$root/sample-frameworks"

# Each build tool as the projects run it, in the current directory, reading that repository.
gradle() {
  ./gradlew --console=plain --max-workers=2 -Dmaven.repo.local="$repository" "$@"
}
maven() {
  ./mvnw -B -Dmaven.repo.local="$repository" "$@"
}

log=$(mktemp)
stage=$(mktemp -d)
trap 'rm -rf "$log" "$stage"' EXIT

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

# The proptastic report's first line, which names the property and says how it failed.
header() {
  grep -m 1 -E "failed (after [0-9]+ tr(y|ies) \(seed $seed\)|on example)" "$1" |
    sed -e 's/^\[ERROR\]//' -e 's/^[[:space:]]*//'
}

# Runs a build tool in the current directory, which must fail, and writes what it printed to the
# file $2, which must then hold the text $3: run <project> <file> <text> <command…>.
run() {
  project=$1 shown=$2 expected=$3
  shift 3
  rm -rf build target .proptastic
  if PROPTASTIC_SEED=$seed "$@" > "$log" 2>&1; then
    echo "frameworks: $project passed under $1, but its property fails on purpose" >&2
    exit 1
  fi
  rm -rf build target .proptastic
  case $shown in
    *gradle.txt) gradle_failure "$project" "$log" > "$shown" ;;
    *) maven_failure "$project" "$log" > "$shown" ;;
  esac
  if ! grep -q "$expected" "$shown"; then
    cat "$log" >&2
    echo "frameworks: $project printed no '$expected' under $1" >&2
    exit 1
  fi
}

# Runs a build tool in the current directory, which must pass: passes <project> <command…>.
passes() {
  project=$1
  shift
  rm -rf build target .proptastic
  if ! PROPTASTIC_SEED=$seed "$@" > "$log" 2>&1; then
    cat "$log" >&2
    echo "frameworks: $project failed under $1, but should pass" >&2
    exit 1
  fi
  rm -rf build target .proptastic
}

# The same property, the same seed: the same report, whichever tool ran it.
same_report() {
  if [ "$(header "$2")" != "$(header "$3")" ]; then
    echo "frameworks: $1's report differs under Gradle and Maven" >&2
    exit 1
  fi
}

for project in $projects; do
  echo "frameworks: $project"
  (
    cd "$project"
    if [ "$project" = main ]; then
      run "$project" gradle.txt 'shrunk counterexample' \
        gradle run
      run "$project" maven.txt 'shrunk counterexample' maven compile exec:java
    else
      run "$project" gradle.txt 'shrunk counterexample' \
        gradle test
      run "$project" maven.txt 'shrunk counterexample' maven test
    fi
    same_report "$project" gradle.txt maven.txt
  )
done

# JUnit 6 runs the same test as JUnit 5 does, and the test-frameworks page says it prints the
# same failure: so it must, under each build tool.
for shown in gradle.txt maven.txt; do
  if ! cmp -s "junit5/$shown" "junit6/$shown"; then
    diff "junit5/$shown" "junit6/$shown" >&2 || true
    echo "frameworks: junit6's $shown differs from junit5's (above), which the docs say it doesn't" >&2
    exit 1
  fi
done

# The quickstart's later steps run in a copy of the project with each step's file put in place,
# so the project in the repository stays as the page's first steps show it. The copy gets wrappers
# of its own, since the project's are links to those beside it.
quickstart=$root/sample-frameworks/quickstart
cp -RL "$quickstart/." "$stage/"
cp -R gradle "$stage/"
cd "$stage"
rm -rf .gradle src/pin src/fix src/assertj src/assertj-pin ./*.txt

echo "frameworks: quickstart, pinned"
cp "$quickstart/src/pin/java/SortTest.java" src/test/java/
run quickstart "$quickstart/pinned-gradle.txt" 'failed on example' \
  gradle test
run quickstart "$quickstart/pinned-maven.txt" 'failed on example' maven test
same_report quickstart "$quickstart/pinned-gradle.txt" "$quickstart/pinned-maven.txt"

echo "frameworks: quickstart, with AssertJ"
cp "$quickstart/src/assertj/java/SortTest.java" src/test/java/
run quickstart "$quickstart/assertj-gradle.txt" 'shrunk counterexample' \
  gradle test
run quickstart "$quickstart/assertj-maven.txt" 'shrunk counterexample' maven test
same_report quickstart "$quickstart/assertj-gradle.txt" "$quickstart/assertj-maven.txt"

echo "frameworks: quickstart, with AssertJ, pinned"
cp "$quickstart/src/assertj-pin/java/SortTest.java" src/test/java/
run quickstart "$quickstart/pinned-assertj-gradle.txt" 'failed on example' \
  gradle test
run quickstart "$quickstart/pinned-assertj-maven.txt" 'failed on example' maven test
same_report quickstart "$quickstart/pinned-assertj-gradle.txt" \
  "$quickstart/pinned-assertj-maven.txt"

echo "frameworks: quickstart, fixed"
cp "$quickstart/src/fix/java/Sort.java" src/main/java/
passes quickstart gradle test
passes quickstart maven test
cp "$quickstart/src/pin/java/SortTest.java" src/test/java/
passes quickstart gradle test
passes quickstart maven test
cd "$root/sample-frameworks"

# A test two classes inherit is a property of each class (decision 214), as each framework says
# which class is running. In a copy of its project, with inherited/'s tests in place of its own.
# inherits <project> <inherited's folder>
inherits() {
  echo "frameworks: $1, inherited"
  rm -rf "$stage/inherited"
  mkdir "$stage/inherited"
  cp -RL "$1/." "$stage/inherited/"
  cp -R gradle "$stage/inherited/"
  rm -rf "$stage/inherited/src/test" "$stage/inherited/.gradle"
  cp -R "inherited/$2/." "$stage/inherited/"
  (
    cd "$stage/inherited"
    if ! PROPTASTIC_SEED=$seed gradle test > "$log" 2>&1; then
      cat "$log" >&2
      echo "frameworks: $1's inherited tests failed, but should pass" >&2
      exit 1
    fi
    for class in LeatherTest VelvetTest; do
      if ! grep -qF "\"$class#neverInDebt()\"" build/proptastic/properties.json; then
        cat build/proptastic/properties.json >&2
        echo "frameworks: $1 has no property of $class's own" >&2
        exit 1
      fi
    done
  )
}
inherits junit5 junit
inherits junit6 junit
inherits testng testng
inherits spock spock

if [ "$mode" = check ] && [ -n "$(git status --porcelain -- '*.txt')" ]; then
  git status --short -- '*.txt' >&2
  git diff -- '*.txt' >&2
  echo "frameworks: what a framework prints has changed (above): run scripts/frameworks.sh," >&2
  echo "frameworks: read the diff, and commit it with the page's blocks" >&2
  exit 1
fi
