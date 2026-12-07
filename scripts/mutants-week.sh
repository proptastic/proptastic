#!/bin/sh
# The week's whole mutastic run of the library, on a machine of the project's own, as every mutant
# at once takes days of GitHub's runners (.github/workflows/mutants.yml runs a share a night).
# A timer runs it, as a user with nothing else to reach, from a fresh clone of main it makes just
# before: it isn't a GitHub runner, so nothing a pull request says can run here.
#
#   scripts/mutants-week.sh
#
# The timer's units are in scripts/mutants-week/.
#
# The whole run fails on a miss that isn't in the baseline, and holds the score to FLOOR, the
# score the library had when the floor was set, rounded down: raise it as tests catch more, never
# lower it. Then the baseline is pruned of the mutants the tests catch now.
#
# What it reads from the environment:
#   MUTASTIC        the mutastic command (default: mutastic)
#   STATE           where it keeps the run record, the report and the week's summary
#                   (default: ~/.local/state/proptastic-mutants)
#   GH_TOKEN        with it, the summary goes on issue MUTANTS_ISSUE and a pruned baseline goes up
#                   as a pull request; without it, both stay in STATE
#   MUTANTS_ISSUE   the issue the summary is a comment on
set -u

FLOOR=69
REPOSITORY=proptastic/proptastic

mutastic=${MUTASTIC:-mutastic}
state=${STATE:-$HOME/.local/state/proptastic-mutants}
record=$state/record
week=$(date -u +%Y-%m-%d)
mkdir -p "$state" "$record"
cd "$(dirname "$0")/.." || exit 2

# Mutants run side by side only when the tests write nothing where another run would read it.
# The corpus and saved counterexamples are left out: a mutant's failing input, kept, would be
# replayed against the next mutant. The whole run, four mutants at a time, took 11 hours on a
# 32-thread machine when the floor was set (5 Dec 2026): 10,414 mutants.
export PROPTASTIC_CORPUS=off PROPTASTIC_REPLAY=false

# The run is one share of one: the whole run, whose results it keeps, so the baseline is pruned
# from them below rather than by running every mutant again. Its record is last week's, so this
# run says how it moved and names a test whose catches came and went.
# Both tiers, as the workflow runs them (AGENTS.md's "Test tiers").
share=build/mutastic/suites/allTests/shares/1-of-1
mkdir -p "$share"
cp -R "$record/." "$share/" 2>/dev/null

# TLC's jar, which the test task depends on and mutastic 1.5.0 doesn't fetch.
./gradlew --quiet fetchTlaTools || exit 2

"$mutastic" run . ":" --suite=allTests --shard=1/1 --fail-on-new --format=jsonl \
  > "$state/events.jsonl" 2> "$state/run.err"
judged=$?
sh scripts/score-floor.sh "$state/events.jsonl" "$FLOOR" > "$state/floor.txt" 2>&1
floored=$?

rm -rf "${record:?}"
cp -R "$share" "$record"
cp "$share"/mutation.* "$state/" 2>/dev/null

# Taking the baseline from a share is mutastic 1.5.1's (its decision 73); 1.5.0 refuses it.
if ! "$mutastic" baseline . ":" --prune --from-shards="$share" > "$state/prune.txt" 2>&1; then
  refused=$(tail -n 1 "$state/prune.txt")
  echo "The baseline wasn't pruned: $refused" > "$state/prune.txt"
fi
pruned=$(git status --porcelain -- .mutastic/baseline.yaml)

{
  echo "The week's whole mutastic run of main ($(git rev-parse --short HEAD)), $week:"
  echo
  tail -n 1 "$state/floor.txt"
  if [ "$judged" -ne 0 ]; then
    echo "It found a miss that isn't in the baseline: see the report from STATE."
  fi
  cat "$state/prune.txt"
} > "$state/summary.md"

if [ -n "${GH_TOKEN:-}" ]; then
  if [ -n "${MUTANTS_ISSUE:-}" ]; then
    gh issue comment "$MUTANTS_ISSUE" --repo "$REPOSITORY" --body-file "$state/summary.md"
  fi
  if [ -n "$pruned" ]; then
    branch=mutants/prune-$week
    git switch --quiet -c "$branch"
    git add .mutastic/baseline.yaml
    git -c user.name="proptastic mutants" -c user.email="mutants@proptastic.invalid" \
      commit --quiet -m "test: prune the mutastic baseline" \
      -m "The week's whole run, $week: $(tail -n 1 "$state/prune.txt")"
    git -c credential.helper= -c credential.helper='!gh auth git-credential' \
      push --quiet origin "$branch" &&
      gh pr create --repo "$REPOSITORY" --head "$branch" \
        --title "test: prune the mutastic baseline" --body-file "$state/summary.md"
  fi
fi

[ "$judged" -eq 0 ] && [ "$floored" -eq 0 ]
