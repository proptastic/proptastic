#!/bin/sh
# Runs the tests twice in a row in this working tree and fails if the second run's results differ
# from the first's. A test that reads what an earlier run left, a saved counterexample, a corpus
# entry or an event, passes on a clean checkout and fails on the next run, or passes for the wrong
# reason; mutastic runs the tests again and again. OwnFolders gives each test folders of its own
# and the settings its JVM started with; this holds the suite to it.
#
# sh scripts/test-twice.sh [--again] [root project's test task...]   # :test by default
#
# --again takes the results a run already left, as `just ci`'s, for the first run, and runs once.
set -eu
cd "$(dirname "$0")/.." || exit 2
again=false
if [ "${1:-}" = --again ]; then
  again=true
  shift
fi
if [ "$#" -eq 0 ]; then
  set -- :test
fi
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

# Each test case of the root project's task $1 and how it ended, one per line, sorted.
outcomes() {
  find "build/test-results/${1##*:}" -name 'TEST-*.xml' -print 2>/dev/null | sort |
    while read -r file; do
      awk '
        function said(attribute,    found) {
          if (match($0, " " attribute "=\"[^\"]*\"")) {
            found = substr($0, RSTART, RLENGTH)
            sub("^ " attribute "=\"", "", found)
            sub("\"$", "", found)
            return found
          }
          return ""
        }
        function ended(how) {
          if (open != "") print open "\t" how
          open = ""
        }
        /<testcase / {
          ended("passed")
          open = said("classname") "#" said("name")
          if ($0 ~ /\/>[[:space:]]*$/) ended("passed")
          next
        }
        /<failure|<error/ { ended("failed") }
        /<skipped/ { ended("skipped") }
        /<\/testcase>/ { ended("passed") }
      ' "$file"
    done | sort
}

run() {
  # --rerun: the second run is a run, not Gradle saying the first is up to date.
  ./gradlew "$1" --rerun --continue -q >"$work/gradle.txt" 2>&1 || true
}

for task in "$@"; do
  if [ "$again" = false ]; then
    run "$task"
  fi
  outcomes "$task" >"$work/first.txt"
  if [ ! -s "$work/first.txt" ]; then
    cat "$work/gradle.txt" >&2 2>/dev/null || true
    echo "test-twice: $task has no results to compare" >&2
    exit 1
  fi
  run "$task"
  outcomes "$task" >"$work/second.txt"
  if ! diff -u "$work/first.txt" "$work/second.txt"; then
    echo "test-twice: $task's second run in this tree differs from its first, above" >&2
    exit 1
  fi
  if grep -q "	failed$" "$work/first.txt"; then
    grep "	failed$" "$work/first.txt" >&2
    echo "test-twice: $task failed, the same both times" >&2
    exit 1
  fi
  echo "test-twice: $task, $(wc -l <"$work/first.txt" | tr -d ' ') tests, the same twice"
done
