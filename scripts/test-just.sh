#!/bin/sh
# Tests intro-check.sh, what justfile-check holds `just intro`'s text to, in a repository of its
# own in a temporary directory. mutastic's copy also tests its run.sh; proptastic has no `just
# run`. Run it after changing intro-check.sh:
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
cp "$here/intro-check.sh" "$work/top/scripts/"
cd "$work/top" || exit 2

# The intro's check, on a justfile with two verbs.
git init -q . && git config user.email test@example.com && git config user.name test
cat > justfile <<'EOF'
# Sets up
setup:
    true

# Prints the intro
intro:
    cat .github/intro.txt
EOF
touch README.md

# checks <expected exit> <case> <intro text>: intro-check.sh passes or fails on the text.
checks() {
  cases=$((cases + 1))
  printf '%s\n' "$3" > .github/intro.txt
  git add -A
  sh scripts/intro-check.sh "$just" > /dev/null 2> "$work/err"
  status=$?
  if [ "$status" != "$1" ]; then
    fail "intro-check.sh exited $status, not $1, on $2:"
    sed 's/^/  /' "$work/err" >&2
  fi
}
checks 0 "verbs and paths that exist" "Try it: just setup, then just intro.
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
