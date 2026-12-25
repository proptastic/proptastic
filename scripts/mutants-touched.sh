#!/bin/sh
# The pull request gate's second run (.github/workflows/mutants.yml): after `mutastic run --since`,
# which runs the mutants on the lines a change made, the rest of the mutants in the methods it
# touched. It fails on one that no test catches and the baseline and the ignores don't name.
#
#   scripts/mutants-touched.sh BASE              run them, and fail on a new miss
#   scripts/mutants-touched.sh --ids BASE [LIST] only print their ids, split by commas
#
# A mutant's id is a hash of its class, its method's signature, its site's place among the
# method's sites and its change (`mutastic explain` says so), not of its line. So a change to a
# method's signature, or a new branch or call in it, gives the method's later mutants new ids,
# though their lines didn't change. A miss in the baseline then reads as a new miss, and as
# `--since` runs only the changed lines, the pull request passed and the night's share failed on
# it. Running every mutant of a method the change touched finds such a miss on the pull request
# that moved it, for a test to catch.
#
# BASE is what the change is diffed against, as --since takes it. LIST is `mutastic mutants`'s
# list of the build, read from the file given, else made here.
#
# `mutastic run --only` can't take --fail-on-new, so the run's events are judged here: a mutant
# that survived or no test reached, named in neither .mutastic/baseline.yaml nor
# .mutastic/ignores.yaml, is new.
set -eu

only_ids=false
if [ "${1:-}" = --ids ]; then
  only_ids=true
  shift
fi
base=$1
listed=${2:-}
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
if [ -z "$listed" ]; then
  listed=$work/mutants.txt
  mutastic mutants . ":" >"$listed"
fi

# The new side's changed lines of the library's sources, `path line` each.
changed=$(git diff -U0 "$(git merge-base "$base" HEAD)" -- 'src/main/java/*.java' | awk '
  /^\+\+\+ b\// { path = substr($0, 7); next }
  /^@@/ {
    split($3, span, ",")
    first = substr(span[1], 2)
    count = (2 in span) ? span[2] : 1
    for (line = first; line < first + count; line++) print path, line
  }')

if [ -z "$changed" ]; then
  $only_ids || echo "mutants-touched: the change touched no method of the library's"
  exit 0
fi

# A mutant's line: `m1234abcd path:line:column operator change in Class.method()`; its method is
# the text after its last " in ", a lambda's with its enclosing method's.
printf '%s\n' "$changed" | awk '
  NR == FNR { touched[$1, $2] = 1; files[$1] = 1; next }
  /^m[0-9a-f]+ / {
    split($2, place, ":")
    path = place[1]; line = place[2] + 0
    if (!(path in files)) next
    method = $0
    sub(/.* in /, "", method)
    sub(/ \(a lambda\)$/, "", method)
    key = path SUBSEP method
    if (!(key in low) || line < low[key]) low[key] = line
    if (!(key in high) || line > high[key]) high[key] = line
    count++
    id[count] = $1; at[count] = path SUBSEP line; of[count] = key
  }
  END {
    # A changed line inside a method, or above its first mutant (its signature, say), with no
    # other method between: that method.
    for (spot in touched) {
      split(spot, part, SUBSEP)
      path = part[1]; line = part[2] + 0
      nearest = ""
      inside = 0
      for (key in low) {
        split(key, k, SUBSEP)
        if (k[1] != path) continue
        if (low[key] <= line && line <= high[key]) {
          hit[key] = 1
          inside = 1
        } else if (low[key] > line && (nearest == "" || low[key] < low[nearest])) {
          nearest = key
        }
      }
      if (!inside && nearest != "") hit[nearest] = 1
    }
    for (i = 1; i <= count; i++)
      if ((of[i] in hit) && !(at[i] in touched)) printf "%s%s", (n++ ? "," : ""), id[i]
    if (n) print ""
  }' - "$listed" >"$work/ids"

ids=$(cat "$work/ids")
if $only_ids; then
  [ -z "$ids" ] || echo "$ids"
  exit 0
fi
if [ -z "$ids" ]; then
  echo "mutants-touched: no mutant left in the methods the change touched"
  exit 0
fi
echo "mutants-touched: $(echo "$ids" | tr ',' '\n' | wc -l) more mutants, in the methods the change touched"

# Exit 1 is a mutant missed, which the baseline may name; 2 and up is the run going wrong.
status=0
mutastic run . ":" --suite=allTests --only="$ids" --no-suggestions --format=jsonl \
  --progress=none >"$work/events.jsonl" || status=$?
if [ "$status" -gt 1 ]; then
  echo "mutants-touched: mutastic ended with $status" >&2
  exit "$status"
fi

grep -ohE '^ *- id: m[0-9a-f]+' .mutastic/baseline.yaml .mutastic/ignores.yaml 2>/dev/null |
  sed 's/.*id: //' >"$work/known"
new=$(jq -r 'select(.reason == "mutant-finished")
    | select(.status == "Survived" or .status == "NoCoverage")
    | [.id, "\(.location.file):\(.location.line)", .mutation.description] | @tsv' \
  "$work/events.jsonl" | grep -vFf "$work/known" || true)
if [ -n "$new" ]; then
  echo "mutants-touched: new misses in the methods the change touched, not on its lines:"
  printf '%s\n' "$new" | sed 's/^/  /'
  echo "A miss in the baseline under a new id counts: catch it with a test."
  exit 1
fi
echo "mutants-touched: no new miss in the methods the change touched"
