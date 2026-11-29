#!/bin/sh
# Tests start-here-check.sh, what justfile-check holds `just start-here`'s text to, in a repository
# of its own in a temporary directory. mutastic's copy also tests its run.sh; proptastic has no
# `just run`. Run it after changing start-here-check.sh:
# sh scripts/test-just.sh [just]
here=$(cd "$(dirname "$0")" && pwd) || exit 2
just=${1:-just}
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
failures=0
cases=0

fail() {
  echo "FAIL: $1" >&2
  failures=$((failures + 1))
}

sample=sample
mkdir -p "$work/top/scripts" "$work/top/.github" "$work/top/$sample" "$work/top/other"
cp "$here/start-here-check.sh" "$work/top/scripts/"
cd "$work/top" || exit 2

# The start-here check, on a justfile with two verbs.
git init -q . && git config user.email test@example.com && git config user.name test
cat > justfile <<'EOF'
# Sets up
setup:
    true

# Prints where to start
start-here:
    cat .github/start-here.txt
EOF
touch README.md

# checks <expected exit> <case> <text>: start-here-check.sh passes or fails on the text.
checks() {
  cases=$((cases + 1))
  printf '%s\n' "$3" > .github/start-here.txt
  git add -A
  sh scripts/start-here-check.sh "$just" > /dev/null 2> "$work/err"
  status=$?
  if [ "$status" != "$1" ]; then
    fail "start-here-check.sh exited $status, not $1, on $2:"
    sed 's/^/  /' "$work/err" >&2
  fi
}
checks 0 "verbs and paths that exist" "Try it: just setup, then just start-here.
Where things are: $sample, other/, scripts/
Read next: README.md (https://example.com/a/b)
All verbs: just"
checks 1 "a verb with no recipe" "Try it: just build"
checks 1 "a path that isn't there" "Where things are: crates/"
checks 1 "a file that isn't there" "Read next: ARCHITECTURE.md"
doubled='just run'' run'
checks 1 "a leading run" "Try it: $doubled $sample"
printf '%s\n' "- $doubled" > CHANGELOG.md
checks 0 "a leading run in the changelog" "All verbs: just"
printf '%s\n' "$doubled $sample" > CONTRIBUTING.md
checks 1 "a leading run in CONTRIBUTING.md" "All verbs: just"

echo "$cases cases, $failures failed"
[ "$failures" -eq 0 ]
