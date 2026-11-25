# Java spike: a shared corpus and execution budgets

When mutastic runs a property against mutant after mutant, can the inputs that caught earlier
mutants be tried first? And can a property's cost be capped by a real limit, so a pull request
run stays cheap and a nightly run makes it better? This note covers both halves of the spike:
proptastic's corpus and budgets, and mutastic passing them to each mutant's run. Then the
measurements on `sample/`, what they show and don't, and the open questions.

The design follows sections 3 to 7 of Brian's note `property-based testing.md`: mutation-guided
property testing, counterexample caching, verification as a configurable budget, and the
`.tastic/corpus` layout. Everything here is clean-room; no jqwik code was read, downloaded or run.

## What was built

### proptastic: the corpus (`core/Corpus.java`)

- **Layout.** There's one directory per property, `.proptastic/corpus/<signature>/`, for example
  `.proptastic/corpus/twoFieldsRoundTrip__/`. It's keyed on the test method's signature only, as
  the random stream is, so mutastic's renamed copies (`FieldsProperties__m7`) share it.
- **Entries are content-addressed.** Each is one file, `<16 hex digits>.txt`, named by the first
  16 hex digits of the SHA-256 of its `choices=` line. The same input found twice, or on two
  machines, is the same file:

  ```text
  proptastic.corpus/v1
  choices=1/1 1/1112063 1/1 0/1112063 1/1 0/1112063 0/1 1/1 793335/1112063 … 0/1
  input=first = "baa", second = "󂋷aa®>\\ab…"
  ```

  - `choices` is the typed choice sequence, each value with its bound. It replays through the
    existing `Choices.replay`, exactly as a saved failure does.
  - `input` is the rendered input, for a person reading the directory. It isn't part of the hash
    and is never read back.
  - Writes go to a temporary file and are then moved into place atomically, so a reader in another
    worker JVM never sees half an entry. A write that fails never fails the test.
- **Order of a property's run:**
  1. its examples;
  2. a saved failure, if replay is on;
  3. its corpus entries, in shortlex order of their choices (fewer first, then smaller);
  4. its random tries.

  Shortlex makes the order the same on every machine, whenever each entry was written.
- **Entries count toward tries.** With 100 tries and 3 entries, the property runs 3 entries and
  then 97 random tries.
- **A random try that matches an entry is skipped.** If a random try draws exactly the choices of
  an entry that has already run, it isn't run again and isn't counted. Without this, an entry
  would take the place of a random try and repeat one of the others. With it, a cold corpus can
  only reorder the inputs a property tries; it never changes which ones are tried (see below).
- **Settings:**
  - `proptastic.corpus=<dir>` sets where the corpus lives (`.proptastic/corpus` by default), and
    `proptastic.corpus=off` turns it off;
  - `proptastic.corpus.record=true` adds each failing input to the corpus. On a mutant's run
    shrinking is off, so the input is recorded unshrunk; elsewhere it's recorded shrunk.

### proptastic: budgets and profiles (`core/Settings.java`, `Runner.java`)

- **`proptastic.budget=<duration>`** stops trying when time runs out. You can write it as `500ms`,
  `2s`, `1m`, `1h` or `PT2S`.
  - The property passes, with a note on stderr:
    `proptastic: <test> passed 37 of 100 tries before its budget of 50ms ran out`.
  - The event gets `"budget": "50ms"`.
  - The budget is checked before every try, corpus entries included. Shrinking isn't covered by
    it; shrinking keeps its own run budget.
- **`proptastic.tries`** is the try budget. As before, it beats `.tries(n)` in code.
- **`proptastic.profile`**, or the environment variable `PROPTASTIC_PROFILE`, takes one of three
  values:

  | Profile | Tries | Corpus | Records failures |
  |---|---|---|---|
  | `local` (default) | `.tries(n)`, with `proptastic.tries` over it | first, counted among the tries | only if `proptastic.corpus.record=true` |
  | `pr` | every entry, then `proptastic.tries` random tries, else 10. The chain's `.tries(n)` doesn't apply | all of it, not counted | as `local` |
  | `nightly` | 10 × `.tries(n)`, with `proptastic.tries` over it | first, counted | yes, unless `proptastic.corpus.record=false` |
- **Events.** A passing event now carries `corpus` (how many entries were replayed) and `profile`.
  A failing one carries `fromCorpus`.
- **A measuring aid.** `proptastic.log=<file>`, or the environment variable `PROPTASTIC_LOG`,
  appends one tab-separated line per property run: class, signature, whether recording was on,
  outcome (`passed`, `failed` or `budget`), tries, entries replayed, whether a failure came from the
  corpus or a random try, and microseconds. The table below is computed from it.
- **The random stream** is still keyed on the seed and the method's signature only. The corpus
  doesn't change it.
- **Tests:** `CorpusTest`, 8 of them.
  - A recorded failure fails on try 1 next time, and the same input stays one entry.
  - The entry file's format and its hash name.
  - An entry runs first and a random try it matches is skipped: the run tries the same three
    inputs, reordered.
  - `pr` runs every entry plus 10 random tries, or plus `proptastic.tries`.
  - `nightly` makes 10 × the tries and records.
  - A budget that runs out passes, and the duration forms are parsed.
  - `proptastic.corpus=off` turns the corpus off.

  The whole suite passes: 60 core tests plus the showcase's.

### mutastic (`demo/proptastic-hook`, local commit, not pushed)

- **`PropertyTests.proptasticArgs(...)` (api)**, added to the worker's JVM after `jvmArgs()`:
  - `-Dproptastic.corpus=<working dir>/.proptastic/corpus`, as an absolute path so every worker
    shares one corpus. If the person's own JVM arguments name a corpus, theirs is kept;
  - `MUTASTIC_PROPERTY_CORPUS=off|<dir>` overrides it;
  - `MUTASTIC_PROPERTY_TRIES=N` and `MUTASTIC_PROPERTY_BUDGET=<duration>` become
    `-Dmutastic.proptastic.tries` and `-Dmutastic.proptastic.budget` for the worker.

  These are environment variables for the spike; a real version would add CLI flags.
- **`PropertyBudget` (worker)** works like `Shrinking`:
  - on every `RUN` or `FRESH` (a mutant's run), it sets `proptastic.corpus.record=true`, plus
    `proptastic.tries` and `proptastic.budget` if the run was given them;
  - on `COVER`, it puts back the person's values.

  So the coverage pass is the person's run: it replays the corpus with their tries and records
  nothing.
- **Order, as settled:**
  1. the baseline (the coverage pass) runs first and records nothing;
  2. the mutants follow in mutastic's dispatch order. Each mutant's run replays everything
     recorded before it and records what catches it.

  With `--workers=1` this order is fixed. With more workers, which entries a mutant sees depends
  on timing (see below).
- **Tests and build.** There are unit tests for `proptasticArgs` and `PropertyBudget`. The full
  `./gradlew build` passed, and no floor was changed.

### The rare-input property (`sample/`)

`Fields.join` and `Fields.split` join fields with `|` and escape `|` and `\` inside a field. The
property is:

```java
@Test void twoFieldsRoundTrip() {
  forAll(strings(), strings())
      .check((first, second) ->
          assertEquals(List.of(first, second), Fields.split(Fields.join(List.of(first, second)))));
}
```

Only a field that holds `|` or `\` reaches the escaping. A random code point is any given ASCII
character about 1 time in 800, so a string of about 7 code points holds a `|` roughly 1 time in
110. That puts 8 mutants out of reach at 10 tries.

## Measurements

All runs are on `sample/`, with 67 mutants (65 scored, 2 arid). The command is
`mutastic run . --workers=1 --threshold=0`, on JDK 25, on an M1. mutastic's seed is fixed (`0x0`)
and proptastic's shrinking is off on mutants' runs.

- **"Tries"** is the total across every property run during mutants' runs; the coverage pass isn't
  counted.
- **"Tries to kill"** is the try a caught mutant failed on.
- **"Cold"** starts with no corpus. **"Warm"** starts from the corpus the named run left.

Each run was made twice:

- every row with a try budget, cold or warm, gave identical per-mutant statuses, identical try
  counts and identical log lines in both runs;
- the only difference in the logs was the order of the two `ListsProperties` methods inside a
  class, which the engine orders by measured time. The lines themselves were the same.

| Run | Corpus | Budget | Score | Caught / missed | Tries | Median tries to kill | Mean tries to kill | Caught from corpus | Corpus files after | Wall (run 1 / run 2) |
|---|---|---|---|---|---|---|---|---|---|---|
| (a) | off | 100 tries (default) | 80.0% | 52 / 13 | 2,232 | 1 | 10.2 | 0 | 0 | 12.5 s / 3.3 s |
| (b) | cold | 100 tries | 80.0% | 52 / 13 | 1,895 | 1 | 3.75 | 45 | 7 | 9.3 s / 3.1 s |
| (c) | off | 10 tries | 67.7% | 44 / 21 | 300 | 1 | 1.14 | 0 | 0 | 7.2 s / 3.7 s |
| (d) | cold | 10 tries | 67.7% | 44 / 21 | 298 | 1 | 1.09 | 39 | 5 | 5.4 s / 8.3 s |
| (b) warm | warm from (b) | 100 tries | 80.0% | 52 / 13 | 1,756 | 1 | 1.08 | 52 | 7 | 2.9 s / 7.8 s |
| (d) warm | warm from (b) | 10 tries | **80.0%** | 52 / 13 | **226** | 1 | 1.08 | 52 | 7 | 2.9 s / 7.1 s |
| nightly | cold, `PROPTASTIC_PROFILE=nightly` | 1,000 tries | **81.5%** | 53 / 12 | 20,309 | 1 | 5.83 | 45 | 8 | 3.0 s / 7.2 s |
| (d) warm | warm from nightly | 10 tries | **81.5%** | 53 / 12 | **218** | 1 | 1.09 | 53 | 8 | 6.2 s / 6.9 s |
| local, warm | warm from nightly | 2 tries | 80.0% | 52 / 13 | 88 | 1 | 1.04 | 52 | 8 | 7.9 s / 5.9 s |
| `pr`, warm | warm from nightly | corpus + 2 | 81.5% | 53 / 12 | 123 | 1 | 1.09 | 53 | 8 | 9.2 s / 3.7 s |
| `pr`, warm | warm from nightly | corpus + 0 | 81.5% | 53 / 12 | 91 | 1 | 1.09 | 53 | 8 | 8.3 s / 3.3 s |
| (b), 4 workers | cold | 100 tries | 80.0% | 52 / 13 | 1,895 | 1 | 3.75 | 45 / 44 | 7 | 7.9 s / 7.7 s |
| (d), 4 workers | cold | 10 tries | 67.7% | 44 / 21 | 298 | 1 | 1.09 | 39 / 38 | 5 | 6.6 s / 6.6 s |
| time budget | cold | 1 ms per property | 66.2% | 43 / 22 | 742 / 768 | 1 | 1.09 | 38 | 5 | 5.8 s / 7.1 s |

Which mutants move between rows:

- **(a) to (c), 8 lost.** At 10 tries, all 8 lost are in `Fields`: `c == '|'` is always false,
  `c == '\\'` is always false (in both methods), `||` becomes `&&`, two removed `append()` calls,
  `escaped` is always false, and the assignment to `escaped` is removed.
- **nightly, 1 more.** `m240989e1`: the other removed assignment to `escaped`. 100 tries never
  draw a `\` followed by `|` in the right place, but 1,000 do. A 10-try run on the nightly corpus
  keeps it.
- **local, warm, 2 tries, 1 lost.** `m344015a8`, `c == '|'` is always false. The nightly corpus
  holds 4 entries for `twoFieldsRoundTrip`, and a budget of 2 replays only the 2 smallest in
  shortlex order. The `pr` profile replays them all, so it keeps the mutant.
- **The 1 ms time budget.** The score is the same in both runs, but the statuses differ:
  `m6b1a7b93` and `md35173f0` (`i < fields.size()` is always true or always false) swap between
  caught and missed, depending on how many tries fit in the millisecond.

Wall time here measures mutastic, not proptastic. All 20,309 nightly tries took about 150 ms of
property time, from the log. The rest is the build, the JUnit launch for each mutant, and a
machine shared with another agent's Rust builds; the same row varies by up to 3×. Tries are the
cost to compare.

## What it proves

- **A warm corpus turns a cheap run into a full one.**
  - After one default run, a 10-try budget scores the same as 100 tries (80.0%) on 10× fewer
    tries (226 against 2,232).
  - After one nightly run, 10 tries, or the corpus alone in the `pr` profile (91 tries), score
    what 1,000 tries did (81.5%). The 100-try default never reaches that.

  This is the note's "expensive verification becomes an investment in future inexpensive
  verification", measured.
- **A cold corpus inside one run only reorders.** mutastic fixes the seed, and the stream is
  keyed on the signature, so every mutant draws the same random inputs in the same order. An
  entry recorded during a run was one of the first N inputs, and skipping its duplicate keeps the
  set of inputs each mutant tries the same. So (a) and (b) catch exactly the same mutants, as do
  (c) and (d), and 4 workers match 1 worker.
  - What it buys is fewer tries: 2,232 → 1,895 overall, 906 → 571 on `twoFieldsRoundTrip`, and
    a mean of 10.2 → 3.75 tries to kill.
  - It is safe: worker timing changes only how many catches come from the corpus (45 or 44),
    never a status.
- **The corpus stays small by itself.** A mutant the corpus catches records nothing new, since the
  input is already there. So entries are added only when a random try finds something the corpus
  missed, which works out as a greedy cover: 7 entries account for 52 catches, and the nightly
  run added 1.
- **A try budget is deterministic; a time budget isn't.** Try budgets reproduced exactly in every
  row. The 1 ms budget gave the same score twice, with different mutants. A time budget is a real
  constraint, but mutastic's "caught means caught, every time" needs tries.
- **Budget order matters once the corpus outgrows the budget.** With `local` and 2 tries, shortlex
  order dropped the one entry that caught a nightly-only mutant. `pr` doesn't count the corpus
  toward the budget, so it avoids that.

## What it doesn't prove

- **The sample is small and cheap.** It has 4 properties and 67 mutants, the properties run in
  microseconds, and a median of 1 try to kill (most mutants die on any input). A real suite with
  slow properties is where the saved tries become saved time. That wasn't measured here.
- **The rare-input property was built to show the effect.** How often real mutants need rare
  inputs, which is how much the corpus is worth, is a question for real projects.
- **Which input catches which mutant isn't recorded.** proptastic doesn't know the mutant. Entries
  carry no history, so "inputs that caught similar mutants" isn't ranked yet; every entry runs in
  shortlex order.
- **The cold-run equivalence has an edge case.** It assumes each mutant counts the same tries. A
  mutant that makes `assume()` reject differently, or production code that a domain calls, could
  shift which inputs fall within the first N. Then a cold entry could add a catch.
- **Generators were not changed.** An entry replays by choices, so changing a domain changes what
  an old entry means; it still replays, clamped, but as a different input. Nothing detects that
  yet.

## Open questions

- **Growth and pruning.** Recording happens only on a new catch, so growth is slow. But nothing
  removes an entry:
  - Entries that no longer catch anything (the code was fixed, the mutant is gone) stay forever.
  - A pruning pass could replay every entry against the current mutants, with `--kill-matrix`,
    and keep a minimal cover.
  - Or entries could age out after N runs without being the first to catch something.

  Either way, pruning needs the mutant ↔ entry history that mutastic has and proptastic doesn't.
- **Sharing between machines.** Content addressing makes merging a union of files, with no
  conflicts. Open:
  - whether to commit `.proptastic/corpus` (like a golden file) or keep it out of the
    repository (like a cache: CI artifacts, a remote cache keyed on the property's fingerprint);
  - how a 10-try PR run gets the nightly corpus if it isn't committed.

  It's gitignored in this spike.
- **What the hash should cover.** Right now it covers the choices and their bounds only.
  - Two properties with the same signature in different classes share a directory, because of the
    rule that keeps renamed copies together.
  - The entry doesn't say which domain or generator version produced it.

  A property fingerprint, such as a hash of the domains' description, could key the directory, or
  sit beside the entry so stale entries are found. That's the note's "evidence keyed against
  property fingerprints, generator versions".
- **Which inputs to keep:**
  - unshrunk (what we keep now, cheap, and often catching several mutants at once, because a long
    random string holds both `|` and `\`);
  - shrunk (readable, but often catching only the one mutant);
  - both.

  Shrinking happens later, so keeping the unshrunk input and shrinking it only for a person
  reading it may be the right split. A corpus of failures found on the original code (real bugs)
  probably wants shrunk entries, as the saved-failure file has.
- **Ranking:**
  - Should entries that caught more mutants, or a mutant on the same line or method, go first?
  - Should mutastic pass a hint, the mutated method, so proptastic orders entries by the mutants
    they caught there?

  The hint is the note's "mutation-guided" step 5, and needs history beside each entry.
- **The time budget and determinism.** Should mutastic refuse a time budget, or treat its misses
  as "not checked in time" instead of "missed"? A failure caught by a budgeted run is still real.
  A miss isn't evidence.
- **The `pr` profile's N.** "Every entry plus 10" is unbounded as the corpus grows. A cap on corpus
  replay, newest or most-catching first, may be needed.
- **The header.** A failure on a corpus entry reads like any other, `failed after 1 try`, and its
  rerun line reproduces it only while the corpus is there. Should the header say
  `failed on corpus entry e086a5ae`?
- **mutastic's flags.** The spike uses environment variables. The real ones belong in the CLI and
  `mutastic.yaml` as `--property-tries`, `--property-budget` and `--corpus`, in both editions'
  contract.

## Reproducing

```sh
export JAVA_HOME=~/.gradle/jdks/azul_systems__inc_-25-aarch64-os_x.2/zulu-25.jdk/Contents/Home
./gradlew jar                                  # in java/
cd sample
M=…/proptastic-hook/mutastic-cli/build/install/mutastic/bin/mutastic
rm -rf .proptastic
PROPTASTIC_LOG=/tmp/a.tsv MUTASTIC_PROPERTY_CORPUS=off $M run . --workers=1   # (a)
rm -rf .proptastic; PROPTASTIC_LOG=/tmp/b.tsv $M run . --workers=1           # (b), leaves a corpus
PROPTASTIC_LOG=/tmp/dw.tsv MUTASTIC_PROPERTY_TRIES=10 $M run . --workers=1   # (d) warm
```
