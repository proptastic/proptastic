# Changes

What changes from one release of proptastic's Java edition to the next, written as changes land.
The newest come first: the full record. A release's notes on GitHub are a few highlights, written
for it in `release-notes/`.

## Unreleased

What's merged since the last release waits in [`changes/`](changes/), one file for each entry,
until the next release gathers it here.

## 1.4.0 (1 Jan 2027)

### Additions

- **A stateful test can visit every state of a small model.** `.inEveryState(state)` takes every
  step from every state, in place of random runs, and a pass says so: `passed in every state: 90,
  the furthest 7 steps in`. The states nearest the start come first, so a failure is short. Say what
  the next step depends on, as a value that can be compared; the test fails if it sees that leaves
  something out, or if there are too many states to visit. `.omnistatewise(state)` is the same by
  another name (decision 223).
- **A search of every state can be given more runs.** `.inEveryState(…).limit(1_000_000)` visits a
  model that 100,000 runs, the limit unless it says, don't cover. The failure that runs out names it
  (decision 224).
- **A failure no pin or seed can bring back prints a replay token.** Where the input has no source
  form, or came from a saved counterexample, the corpus or a coverage-guided search, a `replay:` line
  holds the input itself: `PROPTASTIC_REPLAY=pt1_50f2b393_1_0_1_z3 ./gradlew test --tests '…'`, or
  `-Pproptastic.replay=pt1_…`. It runs that one input, on any machine, and is refused if it's from
  another test or the test's domains have changed. Every `property-failed` event for an input has
  it, as `token`, and `PROPTASTIC_TOKENS=on`, or `proptastic run --tokens`, prints it on every one
  (decision 226).

### Changes

- **Steps written as records get tries for each kind of record.** A stateful property makes 500
  tries for each step it can take, but steps drawn from a sealed type, `any(Operation.class)`,
  counted as one step however many records it permits, so such a test made 1,000 tries where the
  same steps by name made 500 each. Each case its domain picks between now counts: a sealed type's
  records, an enum's constants, `oneOf`'s parts. A test of three kinds or more makes more tries, so
  takes longer and can find a failure it missed; `.tries(…)` still wins.
- **Stateful tests find bugs that need one step many times over.** Each try picked its steps from
  all of them, so a run of nothing but `put`, long enough to fill a buffer, hardly ever came up. Now
  a quarter of the runs leave some steps out, each kept or not as a coin falls. A buffer that breaks
  at its ninth item, seldom found before, is found from every seed tried; a bug that needs every
  step takes at most a third more tries. A stateful seed draws other runs than it did; saved
  failures, corpus entries and pins replay as before (decision 222).
- **A long search of every state is about three times faster, and holds far less.** Past 100,000
  runs, `.inEveryState(…)` has a run walk on to the next step not yet taken, in place of starting
  another: a shop of up to 100 gold, 80,601 states, takes 14 seconds and 0.9 GB, from 44 seconds and
  6.3 GB. It visits the same states, and a failure still takes the fewest steps (decision 225).
- **A property no longer slows down as its project grows.** Each one read every other property's
  line in `properties.json` again before it wrote its own. In a project of 300 properties, 100 tries
  of an integer take 1.9 ms in place of 3. A pass also finds sooner that its draws have too many
  values for `.exhaustively()`. The same seed draws the same values.

### Fixes

- **Large numbers that overflow when added shrink to the smallest pair.** A list of longs whose sum
  goes past `Long.MAX_VALUE` could stop at two huge numbers, as shrinking ran out of tries on small
  gains. It now ends at `[1, Long.MAX_VALUE]`, whichever seed found it. Such a failure's
  counterexample changes, and so does its id (decision 212).
- **A budget no longer lets a property pass without a try.** Where `PROPTASTIC_BUDGET` ran out
  before the first try, as a short one could on a busy machine, the property passed having checked
  nothing. At least one try now always runs (decision 213).
- **Health checks judge a run of fewer than 100 tries.** A property with `.tries(50)` whose filter
  threw most values away passed without a word, as the checks waited for 100 random draws. They're
  now judged when the tries end too, on 20 draws or more (decision 46).
- **A test two classes inherit is a property of each.** They shared one saved counterexample, so the
  second class failed on the input the first had saved, only one of the two was recorded, and the
  rerun line named the class the test is written in, which has no tests to run. Each now has its
  own, under JUnit 5 and 6, Spock and TestNG. A counterexample saved for an inherited test before
  this isn't replayed (decision 214).
- **`proptastic fuzz` no longer says it reached more branches than there are.** A branch reached from
  several others counted once for each, so a search could say `15 of 12 branches`. Each now counts
  once.
- **Big numbers shrink to the smallest that fails.** A `BigInteger` that had to stay above 1,000 could
  stop at a number like `9223372036854774840`, as shrinking ran out of tries stepping down two at a
  time. It now ends at 1,000, whichever seed found it. A value found at an edge also shrinks sooner
  beside other large numbers. Such a failure's counterexample changes, and so does its id
  (decision 215).
- **A value's own `toString` can't hide anything in a report.** A line feed or an invisible
  character in it, such as U+202E, which reorders the text after it, was printed as it is. It's now
  escaped, as a string's text already was.
- **Two numbers that start at different minimums shrink to the smallest pair.** One from 1 and one
  from 0 that overflow when added could stop at two huge numbers, as shrinking only moved an amount
  between numbers with the same range. It now also does where both have the same type and the same
  maximum and neither goes below 0. Such a failure's counterexample changes, and so does its id
  (decision 216).
- **A counterexample no longer says `_` for a value where part of it mattered.** A list of versions,
  each made from a major and a minor number by `.map` or `domain(…)`, could print `[_]` when only
  the minor didn't matter, though `["0.0"]` passes. It prints `["1.0"]` now (decision 217).
- **`proptastic fuzz` finds an input that hangs however long it has searched.** What watches for one
  could stop without a word while the search drew its next input, so a hang after that was never
  named and the search never ended.
- **`proptastic fuzz` no longer fails code for comparing on several threads.** What a search keeps of
  the comparisons the code makes could overrun when threads compared at once, and threw
  `ArrayIndexOutOfBoundsException` inside the code, which fuzz then reported as a counterexample.
- **A property that fails with no counterexample is recorded as failed.** One that failed a health
  check, gave up, or never reached a case it had to check wrote no event, so `proptasticRun` said it
  didn't run, and blamed the build. It now writes a `property-inconclusive` event, with why and the
  whole message, and `run`, `explain` and the reports show it as a failure, `failed with no
  counterexample`, with exit status 1 (decision 218).
- **`explain` says when a failure came from its saved counterexample.** A saved counterexample runs
  before any try, so one that failed again read "after 0 tries". It now reads "on its saved
  counterexample", as the failure itself does.
- **A thread failure whose steps never overlapped says why it can still fail.** It ended with `no two
  of the threads' steps overlapped`, which reads as no race at all. It now goes on to say that the
  steps ended otherwise when run again in that order, so they use something outside their state,
  such as what every run shares, a clock, a random number or the thread they run on (decision 219).
- **A long shrink no longer runs the same input twice.** Every 500 runs, shrinking tries two bigger
  moves, and they forgot what it had already run. The runs that wasted now go on making the
  counterexample smaller. A few counterexamples that took the whole budget end smaller, and their
  ids change (decision 220).
- **`any(…)` ends a record that may hold itself more than once.** `any(Tree.class)`, for a
  `record Tree(int value, Optional<Tree> left, Optional<Tree> right)`, drew each child three times
  in four, so two thirds of its trees grew until the stack overflowed. Four levels down, such an
  optional is now empty. A seed draws something else where a draw went that deep, in a record with
  one `Optional` of itself too.
- **`any(…)` draws a sealed type whose subtypes hold another type's tree.** Where each record it
  permits held a type that holds itself, such as a `Tree` with a `List<Tree>`, it was refused with
  `permits no subtype that ends a draw`, though none of them holds the sealed type again.
- **`any(…)` ends types that hold each other as soon as one that holds itself.** Only coming back to
  the first of them counted as a level, so a value grew with the number of types in the ring. Now
  coming back to any of them does, and four levels end it. What a seed draws changes for such types,
  where a draw came back to one other than the first.
- **A step is picked as often wherever it's declared.** With more than four steps, a stateful test
  picked the first four more than the rest, so a bug in the steps declared last could take many
  times the tries to find. Each is now as likely as another (decision 222).
- **Install says how to uninstall the command safely.** It said to remove `~/.local/bin`, where
  other tools keep their commands too. Delete `~/.proptastic` and the one link,
  `~/.local/bin/proptastic`
- **The docs say each thing in the language you chose.** Code in a sentence was Java's for every
  reader, so a Rust or F# reader met `.atMost(…)` where theirs is `.at_most(…)` or
  `Domain.atMost …`. Each now sees their own. Reading every page in all five languages also found
  some 200 mistakes, now fixed: promises no edition keeps, steps that don't work as written, and
  parts C# and F# readers had none of.
- **Two tests that follow TLA+ specs at once no longer break each other.** TLC copies its standard
  modules into the temporary folder under their own names, so two runs at the same time could read a
  module cut short, and say the spec didn't parse. Each run now has a temporary folder of its own,
  as in the other editions.
- **A pass never suggests `.exhaustively()` where it would refuse.** Its hint, `this draws 40 ways`,
  counted as many ways as there were tries, holding each in memory, so a long run could name more
  than the 100,000 `.exhaustively()` runs. It now counts no further than those.
- **Date-times and instants shrink past midnight.** A check that fails from part way through a day,
  such as `instants()` saved as 32-bit seconds, which breaks at 2038-01-19T03:14:08Z, stopped
  shrinking at the next midnight, 2038-01-20T00:00:00Z. It now goes on to the earliest time that
  fails, in `dateTimes()`, `instants()`, `.inZones(…)` and `.inSerials(…)`. What a seed draws is
  unchanged, and saved counterexamples and replay tokens bring back the same input.

### Internal

- **Numbers are checked against the contract's own model.** The contract says how a failure writes a
  number at its type's bound, `Long.MAX_VALUE`, and that rule is now also a program with its
  promises proved. CI draws 10,000 numbers of each of the four types and compares.
- **A conformance scenario for `assume` in a step.** Scenario C11 pins a run whose first step
  assumes and doesn't hold: the step is skipped, the run goes on, and the failure lists the two
  steps taken. A failed step or a discarded try reports otherwise. The `pin` and `facts` masks
  now take a fact stacked under its key, as a stateful failure prints it. Rust, Swift and C#
  adopt it in their own pull requests.
- **`just bench` times a property's run.** It runs the scenarios every edition of proptastic times by
  the same names, each in a JVM of its own, and prints its first check and the median of those after
  it. `just bench list` picks some and `--slow` adds those that take minutes.

## 1.3.0 (24 Dec 2026)

### Additions

- **JUnit 6 is supported, and CI holds it there.** proptastic ran in JUnit 6 already, as it runs
  in any JUnit Jupiter, but the docs named only JUnit 5. They now say both majors are supported,
  the FAQ answers it, and each pull request runs a JUnit 6 example under Gradle and Maven, whose
  failure must read exactly as JUnit 5's.
- **A property whose Lean model isn't built is skipped, not failed, off CI.** Where Lean isn't
  installed or `lake build` hasn't run, a property following `lean(…)` makes no tries and is
  skipped as its test framework skips a test, with one line naming the model, its program and
  `lake build`. Under `CI` it fails as before, so a pipeline can't go green with a model
  unchecked; `PROPTASTIC_MODEL_UNAVAILABLE_SKIP=on` or `off` chooses either way. A model that
  starts and then goes wrong, and a `command(…)` or `java(…)` model that can't start, still fail.
- **A failure shows the name a test is shown by.** A test with JUnit's `@DisplayName`, or a TestNG
  `@Test` with a `description`, has it after its own name in the header, quoted and escaped:
  `keepsSizeNamed ("sorting keeps every element") failed after 3 tries (seed 0x5eed)`. `explain`
  and the reports show it too, and `--only` and `explain` take it as a property's name. The
  manifest and the events carry it as `displayName`, a field added within v1. What a seed draws,
  the property's id and its saved files are unchanged (decision 180).
- **fuzz's `for` and `PROPTASTIC_HEARTBEAT` take ISO-8601's durations, as the budget does.** The
  Gradle and Maven plugins read `for=PT30M` and `PROPTASTIC_HEARTBEAT=PT30S` as `30m` and `30s`,
  as `PROPTASTIC_BUDGET` reads them, so one duration works for every edition and every setting
  that takes one. `for` still refuses no time, and refuses a time below zero.
- **Examples in the API reference.** Each word of the core vocabulary, `forAll`, the domains, the
  chain from `.example` to `.check`, steps and `.follows`, has an example in its Javadoc, and the
  build compiles and runs every one, so an example on javadoc.io passes as it's shown. The doc
  comments are Markdown (`///`), so the source reads as the page does.
- **An example for every word.** The rest of the API reference, the bounds, the domains' words
  from `.atLeast` to `.nonCanonical`, `handles`, `lock`, `spec`, `lean` and the internet module,
  is in Markdown with an example in each word's Javadoc, run by the build. The build now fails on
  a word of the vocabulary with no example (the contract's D9).
- **A failure shows the line it failed on.** AssertJ, JUnit and Truth see only values, so a
  failure said `Expected size: 2 but was: 1` without saying what was asserted. A failure now leads
  with the line of your test the assertion is on, read from its source, then the assertion's own
  message: `↳ assertThat(sorted).hasSameSizeAs(xs)   SortTest.java:20`. A chain over several
  lines reads as one, and a line too wide for the output is cut with `…`. Where the source can't be
  found under `src/`, as Gradle and Maven lay it out, nothing is added (decision 191).
- **A failure leaves out what didn't matter, and says how its draws relate.** A shrunk
  counterexample is small, but small isn't relevant: `new Trade("AAPL", Side.BUY, 2441, 879756)`
  doesn't say the symbol and the side played no part. The explain phase now draws each component
  of a record and each element of a list afresh, as it draws each value, and leaves out those the
  failure holds for any of: `new Trade(_, _, 2441, 879756)`, `xs = [_, _, 0]` (decision 192). A
  named draw that follows an earlier one of its type, equal, one more, one less or negated, is said
  by it where the failure holds whatever the earlier one is: `a = 0, b = a + 1` (decision 193).
  Shrinking brings two draws drawn alike together where that still fails and is smaller, so
  `a = Integer.MAX_VALUE, b = Integer.MIN_VALUE` shrinks on to `a = 0, b = 1`; such a failure gets
  that smaller counterexample, and a new id. What a seed draws is unchanged. The pin line keeps
  every value, and `PROPTASTIC_REDRAWS=0` turns both checks off, but not the shrinking.
- **You can see that a search covers what you meant.** After the line that says which search it
  runs, `proptasticFuzz` and `proptastic:fuzz` say how many of your properties they search and what
  ends each one's search: `searching 6 of 214 properties, 5m each`.
- **Search or run some of your properties without listing them.** `only='*RoundTrip*'` chooses every
  property with an id or a name the pattern matches, where `*` is any run of characters, and
  `skip='*Slow*'` leaves properties out, whatever `only` and `at` choose: `-Pproptastic.only` and
  `-Pproptastic.skip` on Gradle, `-Dproptastic.only` and `-Dproptastic.skip` on Maven, for `run`,
  `fuzz` and `corpus`. A property called exactly what you typed still wins, and a pattern that
  matches nothing, or a `skip` that leaves nothing, is an error. Quote a pattern, as a shell reads
  `*` itself.
- **`explain --format=jsonl` has a [schema](https://docs.proptastic.io/reference/schemas/#explain).**
  Each line says `proptastic.explain/v1`. For a test renamed since its last run, `event` is `null`
  and `replacedBy` names the test at its line now, so a tool never reads an old pass as a last run.
- **`PROPTASTIC_NUMBERS=decimal` writes every number in decimal.** A failure names a number at its
  type's bound, `Integer.MAX_VALUE`, and writes one near a power of two in hex. To compare a failure
  with another tool's, or with numbers you've written down, ask for decimal: the counterexample and
  the pin line both read `2147483647`. The default is `named`, as before (decision 206).
- **proptastic is a Java module, `io.proptastic`, and the internet module is
  `io.proptastic.internet`.** A test that's a module says `requires io.proptastic;`, and
  `opens your.package to io.proptastic;` where a property draws its records. If you wrote
  `requires proptastic;`, the name Java made up from the jar's, change it to `io.proptastic`. A
  test on the class path changes nothing. `proptastic-kotlin` stays on the class path, as it shares
  the library's package.
- **`recursive(…)` draws values that hold others like them,** such as JSON, folders and expressions.
  Give it a domain for the leaves and a function that makes a value from its branches:
  `recursive(numbers, inner -> domain(inner, inner, Add::new))`. Every draw ends, and stays small.
  Where a branch depends on where it is, tell it: `recursive(height, (left, inner) -> …)` draws
  each branch from `inner.apply(left - 1)`, so a balanced tree comes out balanced. A failure shrinks
  further than the same tree drawn by hand: its shape can change, a level lower or a branch in place
  of another, and the rest of the tree stays as it was (decision 207).
- **A test on threads can follow a model:** `.threads(2).follows(PlainAccount::new)`. Steps on
  threads were compared with the same steps taken one at a time on the code, so a step that's wrong
  on one thread as well passed. Give a plain version of the class, with no locks, and what each
  step recorded must also fit some order of the steps on it. Races are found and said as before,
  and a failure that only the model shows says it isn't one (decision 209).

### Changes

- **The `slow` warning names the work that's slow.** Drawing is seldom slow for its sizes: it's
  usually costly work in a `map`, `filter` or `flatMap`, such as hashing a password, which each try
  and each shrink candidate pays again. The warning said only to bound the sizes. It's now laid out
  as `nondeterministic`'s, with the seed and the rerun line, and says to look for that work first:
  do it once, outside the domain, or in the check. Bounding the sizes comes second. The health
  checks page shows a `map` that hashes a password, and the fix.
- **A property in a nested class is named from its outermost class.** An event's `property`, a
  report's `name` and `explain` named `NestedTest$Inner$Deeper#keepsSizeDeep` as
  `Deeper#keepsSizeDeep`, so two classes `WhenDup` nested in different classes shared one; they
  now name it `NestedTest$Inner$Deeper#keepsSizeDeep`. `--only` and `explain` take that form, and
  still take `Deeper#keepsSizeDeep` when it names one property. Only that text changes: the id,
  which was the class's full name already, what a seed draws, saved counterexamples and the
  corpus are as they were (decision 180).
- **A failure only a few inputs cause shrinks to the nearest one.** `forAll(dates())` failing on
  the month ends `plusMonths(1)` clamps shrank to 2001-01-29 from about two seeds in three, and
  stopped at a 31 May from the rest; a year failing every 400th stopped at 1200, 2000 or 2800 about
  half the time. Both now reach 2001-01-29 and 400 from every seed tried, at about 20% more shrink
  runs. A seed draws the same inputs as before, but the counterexample it shrinks to, its pin line
  and the counterexample it saves can differ: a rerun line printed before this release finds the
  same failure and may report a smaller one.
- **A failure under a strict filter shrinks to the least value the filter keeps.**
  `integers().filter(n -> n % 10 == 0)` failing over 100 shrank to `110` from 20 of 300 seeds;
  it stopped at `150` and the like from some and past 10,000 from about two in three, as a value
  the filter rejects read to the shrinker as a pass. Once the other passes are stuck, each value a
  filter drew is now lowered by a binary search whose candidates draw the filter's attempt again
  after them, one higher each time, so one run finds the least value at or above a candidate the
  filter keeps. It reaches `110` from all 300, alone or in a list (decision 183). A filter that
  keeps fewer than one value in a hundred can still stop short. A seed draws the same inputs as
  before, but under a filter the counterexample it shrinks to, its pin line and the counterexample
  it saves can differ.
- **A stateful property makes 500 tries for each step it can take, and at least 1,000.** A bug in
  a stateful test needs a few steps in an order, and 100 tries seldom drew them: the guides' race
  of three orders came up once in 307 tries, and 100 tries found it from 29% of seeds; at the
  2,000 its four steps now make, from every one of 300 (decision 185). A property that says
  `.tries(n)` and `PROPTASTIC_TRIES` win as before, steps on threads keep 100,
  and a property of values keeps 100. What a seed draws is unchanged: a stateful property's first
  100 tries are the ones it drew before, so every printed rerun line still reproduces its failure;
  the tries after them are new, and a property that calls `target()` begins its targeted tries
  later, a quarter of the way into its new count. A `.follows(spec(…))` pass now says it followed
  the spec on its new count of runs.
- **A draw with no name says which of how many it is, and how to name it.** Where a failure named
  a draw it has no name for by its place, `value 2`, under `fails for any:`, in the `sizes` table
  and in events, it now says `value 2 of 3`, so you needn't count the counterexample's values to
  find it. A failure of two or more draws, one with no name, ends with a line saying how to name
  it: `! value 2 of 3 has no name: name its domain with .named("…")`. The line names the first
  such draw `fails for any:` names, the one you're looking at, else the first such draw. A
  lambda's draws are named by its parameters, so this shows only for a check proptastic can't
  read the names of, such as an anonymous class. What a seed draws is unchanged (decisions 187
  and 189).
- **A number at its type's bound reads as the bound's name.** An `int` or a `long` at its largest
  or least value, or 99 or fewer from it, prints as Java names it, `Integer.MAX_VALUE`,
  `Long.MIN_VALUE + 2`, on the counterexample line and the pin line alike, where it printed
  `2147483647`. One within one of a power of two from 2^17 prints in hex, its digits in fours:
  a `long` of 2^32 − 1 is `0xFFFF_FFFF`, pinned as `0xFFFF_FFFFL`. A number of five digits or
  fewer prints as before, and an event's `values` keep every number in decimal. The pin line
  still compiles to the value that failed. What a seed draws is unchanged (decision 188).
- **`fails for any` tries each draw's simplest value first.** A draw that fails only from some
  threshold up was named by `fails for any` though it mattered: five waits of 0 to 100 ms that must
  add up to less than 9 ms shrank to `[0, 0, 0, 0, 9]` and said `fails for any: waits`, as hardly a
  fresh five adds up to less. Each draw is now tried at its simplest value, five 0s here, before
  it's drawn afresh, so the waits mattered, and the failure prints `waits = [_, _, _, _, 9]`
  (decision 197). It costs one try more for each draw. A seed draws the same inputs and shrinks to
  the same counterexample as before, and its pin line is unchanged; only the `fails for any` fact,
  and the parts it no longer hides, can differ.
- **A night of fuzzing no longer ends at its first bug, and a bug it finds fails every run until
  it's fixed.** With `--for` or `--tries`, a find ends its own property's search and the others go
  on, sharing the time it left; `proptastic:fuzz` and `proptasticFuzz` too. Each find goes into the
  property's corpus, which every run replays, so a pull request with that corpus fails on it too;
  `PROPTASTIC_CORPUS_RECORD=false`, or `corpusRecord` in the build, keeps finds out. A property that
  already fails, on a pinned example, its saved counterexample or an input in its corpus, is said
  and not searched: with nothing new found, `fuzz` exits 3. `report.json` lists both, as
  `fuzz.found` and `fuzz.alreadyFailing`. With neither `--for` nor `--tries`, the first find still
  ends the search. The plugins' fuzz worker also takes the build's own `proptastic` settings now, as
  the tests do.
- **Failures shrink further where two things must change at once.** Numbers one apart, `(59, 60)`,
  reach `(10, 9)`; an index into a list drops with the element before it, `[0, 5, 0, 0, 0, 1]` to
  `[1, 0]`; an amount moves from one number to the next; and a tree's branches swap. The public
  [shrinking challenge](https://github.com/jlink/shrinking-challenge)'s eleven failures now end at
  one answer from every seed, but one of 300 in one of them. Such a failure's counterexample
  changes, and so does its id (decisions 193 and 202).
- **Two lists or records that depend on each other shrink the same in every edition.** From `[1]` and
  `[2]`, which must stay one apart, Java reached `[0]` and `[1]` where Rust and Swift stopped; for two
  records it could be the other way round. Each now tries both ways. Such a failure's counterexample
  can change, and so its id (decision 193).
- **More failures shrink to the smallest, in fewer runs.** Numbers that only have to stay in order,
  such as a search tree's keys, drop to `1`, `2`, `3` in one step, where each went down a notch at a
  time. A number can also go down as a later one goes up, so a failure that needs `b = a + 1` ends at
  `a = 0`, not `a = -1`. A failure near a clock change ends at the same date from almost every
  seed. Such a failure's counterexample changes, and so does its id (decision 203).
- **Failures in nested structures, such as a parser's terms, shrink further.** Deleting one part can
  leave a number after it off by one, such as a variable that counts the scopes around it. Shrinking
  now deletes the part and moves that number by one together, where each alone made the failure go
  away. Such a failure's counterexample changes, and so does its id (decision 204).
- **The Javadoc shows only what a test uses.** `io.proptastic.core` listed more than forty public
  classes that are proptastic's own. It now has the five a test meets: `PropertyFailure`, `Step`,
  `FirstSteps`, `ThreadSteps` and `Handle`.
- **The `pr` profile makes each property's own tries.** It ran the corpus and then 10 random tries,
  whatever the property said, and 10 is too few: over 278 pairs of a property and a planted bug,
  10 tries found 45% and 100 found 74%. Now it runs every corpus entry and then the property's
  tries: `.tries(…)`, else 100, and 500 a step for a stateful property (decision 208). To keep a
  pull request's run as short as it was, set `PROPTASTIC_TRIES=10`; to hold back only the slow
  properties, set `PROPTASTIC_BUDGET`, `2s` say.

### Fixes

- **Failsafe's rerun line runs no unit test first.** A property in an integration test printed
  `./mvnw verify -Dit.test='…'`, and `verify` runs every Surefire test before Failsafe's, so a
  failing unit test stopped the build before the property ran again. It now prints
  `./mvnw verify -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false -Dit.test='…'`. A pom that
  sets Surefire's `<failIfNoTests>true</failIfNoTests>` fails that line, as no unit test runs.
- **A cut email never ends its local part in a dot.** `emails(hosts)` cuts a local part to leave
  room for a long host, and the cut could leave a dot at the end, such as `abcdefghij.@…`, which is
  no RFC 5322 dot-atom (decision 94). The cut now drops a trailing dot. A seed that drew such an
  email now draws it without the dot; every other email a seed draws is unchanged, and `emails()`,
  whose hosts are never long enough to cut, draws as before.
- **The agent no longer ends a JDK 17 to 23 test JVM.** It was built for JDK 24 throughout, so an
  older JVM couldn't load its premain and stopped before any test with an
  `UnsupportedClassVersionError`. The premain is now built for 17: below 24 the tests run, nothing
  is rewritten, and the agent says so, as its reference page said it would.
- **An email at a long host stays within 254 characters.** `emails(hosts)` kept one character of
  local part however long the host, so at a host of 253 characters, which `domains(topLevel)` and a
  test's own hosts can give, it drew an email of 255. Such a host now loses its leading labels, as
  `domains(topLevel)` drops them, until one local character fits (decision 194). It draws
  nothing more: a seed draws the same choices, and only an email at such a host is drawn
  differently, at a shorter host under the same domain.
- **A step on a thread checks its precondition before drawing its arguments.** Under
  `.threads(n)`, a step that draws from handles or `fromState` is drawn on the state the first
  steps left. Its precondition was checked there only for a first step, so a thread's step drew its
  arguments even where its precondition didn't hold, and a domain that relied on it could fail to
  draw. Now a thread's step whose precondition doesn't hold there draws nothing and isn't placed on
  its thread; one that is placed still has its precondition checked on each schedule. This changes
  what a seed draws on threads for such steps, so a rerun line printed before this release may
  draw a different run.
- **A double prints the same on Java 17 as on Java 25.** A failure wrote a `double` or `float` with
  the JDK's own `toString`, which before JDK 19 sometimes kept a digit too many: on 17, 1e23 was
  `9.999999999999999E22` and the double nearest 1e-322 `1.0E-322`, where 25 writes `1.0E23` and
  `9.9E-323`. Every JDK now prints JDK 19's shortest form (decision 195), on the counterexample and
  in the pin, so a printed double can change on a JDK before 19. What a seed draws doesn't change,
  nor do counterexample ids, which come from the choices.
- **The `.exhaustively()` hint counts ways, not values.** A random pass over few enough draws
  hinted `this draws 258 values: .exhaustively() checks them all` for `oneOf` a byte or one of its
  ends, though a byte has 256 values: it counts the choice sequences `.exhaustively()` would run,
  and two can draw one value. It now says `this draws 258 ways`, `1 way` for one (decision 196).
- **An array of objects gets a pin line.** A counterexample holding a `String[]`, such as a record
  with `new String[] {null, null}` in it, printed `pin it: .seed(0x…)`, as only primitive arrays
  had a source form. It now prints `.example(new Names(new String[] {null, null}))`, for any array
  whose elements have a source form, nulls and nested arrays included.
- **A pass of every value counts ways, as the hint does.** `.exhaustively()` printed
  `passed every value, all 258` for `oneOf` a byte or one of its ends, though a byte has 256
  values: it counts the choice sequences it ran, and two can draw one value. It now says
  `passed all 258 ways it draws`, `the 1 way it draws` for one (decision 198).
- **A command a plugin prints runs every property it names.** With more than one chosen, the `Ran`
  line, and the one a prune prints, gave `only` once for each, and a build keeps just one of them.
  They now give it once, its values a comma apart:
  `-Pproptastic.only=sortKeepsSize,sortIsOrdered`.
- **Merging a corpus copies in only the properties chosen.** `corpus` with `merge` and `only` copied
  every property's inputs. It now leaves out those of the properties `only` or `skip` does.
- **`how sure:` counts only the tries drawn at random.** A pass that followed a model or a spec, or
  ran on threads, also counted the tries `target` had steered and every value `.exhaustively()`
  ran, so its line claimed more than the tries showed. It now says what its event does.
- **`proptasticExample` and `proptastic:example` pin two counterexamples in one file without a run
  between.** A pin moves every property below it down a line, and the next was looked for on the
  line its last run recorded, so it was refused with "that line has no forAll( now". The lines
  proptastic's own pins added are now allowed for, for a proposal too. Code moved by hand is still
  refused.
- **A map that starts empty follows a TLA+ spec.** TLC prints an empty function as `<<>>`, as it
  prints an empty sequence, so a state or a step's argument holding an empty `Map` never matched the
  spec's. A run whose map started empty failed at once: "isn't one of spec Shelf's initial states".
- **The Gradle and Maven plugins' `explain` says when a test was renamed.** It showed the old name's
  last pass as if the test still ran. It now says the test didn't run, and names the one at its line.
- **The Gradle and Maven plugins' `run` refuses a seed that isn't one before any test runs.** A seed
  copied without its `0x` failed each property on its own. It now says so once, with the command to
  run instead, as `fuzz` did.
- **A record in a package your module doesn't open says what to add.** `any(Line.class)` failed
  with Java's own reflection error; it now names the `opens` line for `module-info.java`. A failure
  that shows such a record prints it by its `toString`, where the report itself used to fail.

### Internal

- **Every public declaration has a doc comment, and Checkstyle fails one without.** The Javadoc
  each module publishes had 187 public types, methods, constructors, fields and enum constants with
  no comment, such as the settings' constants and the CLI's exit codes. Each has one now, and
  `MissingJavadocType`, `MissingJavadocMethod` and `JavadocVariable` fail a new one in `check`, as
  Rust's `missing_docs` and Swift's lint do. They ask for the comment alone: no `@param` or
  `@return` that repeats the signature.
- **`checkDocComments` holds every public declaration to a doc comment.** Checkstyle reads only
  `/** … */`, so it can't see a Markdown comment: `checkDocComments` reads either form as javac
  does, and fails a public declaration with none, as Checkstyle's three checks did.
- **A release's GitHub notes are written for the reader.** They were its section of CHANGELOG.md,
  every change in the words of someone working on proptastic. Each release now publishes
  `release-notes/X.Y.Z.md` instead, a few highlights written in the release commit, benefit first
  and with no pull request or decision numbers, then a link to the changelog's section.
  `scripts/changelog.sh notes` fails without them, so `release-prepare` and the release workflow
  stop before anything is made; RELEASING.md's "Release notes" says how to write them.
- **The tests of each test's own folders pass with the corpus off.** `LeftoversTest` read the
  corpus folder that `OwnFolders` sets, which it leaves unset when `PROPTASTIC_CORPUS=off`, as
  mutastic's runs of the library have it; two of its tests failed there and were left out of those
  runs. They now check the folders the library reads, and the corpus-off branch has a test of its
  own, so both come back into the mutants run.
- **The Javadoc says what was decided, not which decision.** It cited proptastic's contract by
  number, "(decision 120)", which no reader could look up. `checkDocComments` now refuses one, and a
  package with no description. The pages open with an example, and use the system's fonts.

## 1.2.0 (12 Dec 2026)

### Additions

- **`.nonCanonical()` draws base64 cut off part way through a group.** It set a pad bit or got the
  padding wrong, but never left one character over, as `A`, `A=` and `AAAAA` do, so a decoder that
  dropped that character passed. Now it draws that too, and such a failure shrinks to `A`. *Draws
  change* for `.nonCanonical()` base64: the same seed draws other texts. Counterexamples already
  saved replay the same text.
- **`target()` climbs much faster.** It changed one to three choices of the best try and hoped. Now
  it also joins the best try to another good one, takes whichever of the two has been paying off,
  and makes a change that helped again, twice as far each time. Over 200 seeds, a basket that must
  reach 15,000 of prices up to 1,000 is found in 100 tries from 93% of seeds, up from 26%, and a
  list of 60 in 400 tries from every seed, up from 5%. *Draws change* for a property with a
  `target`: after its random quarter, the same seed runs other tries.

### Changes

- **The generated `.gitignore` leaves the corpus out.** `.proptastic/.gitignore` now lists
  `corpus/` beside `fuzz/`: the corpus is a cache, so a new project doesn't commit it by accident,
  and machines each grow their own. A team that wants git as the corpus's channel removes the
  line; `proposals.yaml` stays where git sees it.
- **A long list shrinks to the fewest items, in order.** A failure of many items could run out of
  its 2,000 runs part way: a basket that must reach 15,000 of prices up to 1,000 ended at about 36
  items in no order. It now shrinks to fifteen 1,000s, and twenty different numbers to 0 to 19. A
  size picked by `flatMap` shrinks with the list it sizes, what's left of a sum goes in one item,
  `[500, 1000]`, and a long text shrinks to plain letters. Most failures take about a third fewer
  runs. *Counterexamples change:* the same seed draws the same tries, but may shrink to a simpler
  input than it did.

### Fixes

- **A corpus prune keeps the fewest entries that catch every mutant, as it says.** The Gradle and
  Maven plugins' prune picked them greedily, so entries catching {1,2,3,4}, {1,2,5} and {3,4,6}
  kept all three where the last two do. A search now finds the fewest, the first in order on a
  tie. When no 16 entries catch every mutant it keeps 16 picked greedily and names the mutants
  they miss, and a search past 1,000,000 steps says its cover may not be the fewest.
- **The Maven plugin reads only the test reports this run's build wrote.** It compared each
  report's time against the build's start rounded down to the second, so a report the last run
  wrote in that same second was read as this run's, and the build could fail when no property did.
  It now snapshots the reports before the build and reads only those new or changed after it, so a
  stale report is never this run's, whatever the file system's time is to.

### Internal

- **git blame looks past the google-java-format 2.0.0 reformat.** The reformat touched 181 files,
  so blame landed on it for most lines. The commit is listed in .git-blame-ignore-revs, and
  `just setup` now sets blame.ignoreRevsFile: git does not read the file on its own, and fails
  outright when the config names a missing one.

## 1.1.0 (8 Dec 2026)

### Additions

- **A Privacy page.** The docs say what they record about a reader, linked under every page: no
  cookies, Umami's counts without the IP address, the sample of masked replays and heatmaps, the
  cheatsheet download event, and how to turn it off. A browser that sends Do Not Track is neither
  counted nor recorded.
- **Path text, the `paths` module (provisional).** `paths()` draws path text with the names that
  have broken real tools: `..`, `.git` in another case or with a code point macOS ignores, `git~1`,
  Windows device names such as `CON.txt`, trailing dots and spaces, NFC against NFD, the other
  separator inside a name, and names past 255 characters, each about one name in four, and the
  paths of CVE-2014-9390 one try in 8. `paths(PathProfile.POSIX)` and
  `paths(PathProfile.WINDOWS)` draw under one system's rules. A failure shrinks toward `a`
  (decision 120).
- **Events and reports name cargo and nextest.** The `host` of a `run-started` event and of a run's
  report may now be `cargo` or `nextest`, beside `gradle` and `maven`, for the CLI's runs of a Rust
  project (decision 123). A reader that checks `host` against the schema takes them.
- **`--host` chooses the host.** Every command takes `--host=cargo` to run a Rust project on cargo
  where nextest is installed, so its doctests run, and `--host=maven` to run Maven beside a Gradle
  build, and read what it wrote: `gradle`, `maven`, `cargo` or `nextest` (decision 132). The build
  plugins leave it out, as they do `--edition`: each runs the build it's in.
- **Name a draw with `.named("…")`.** `forAll(integers().named("amount in cents"), strings())`
  shows `amount in cents = 100` in the counterexample, `fails for any` and the sizes table, and
  `/* amount in cents */ 100` in the pin line. The label is for output only, so it needn't be a
  Java name; it wins over the parameter name javac kept, and names a draw where javac kept none.
- **`proptasticFuzz` and `proptastic:fuzz` take a seed, and say theirs.** Every search's seed is
  drawn from `-Pproptastic.seed=0x…` (`-Dproptastic.seed` in Maven), or from one fuzz draws and
  prints on its first line and in its summary, `searched 4.2s · 18,409 tries · seed 0x5eed ·
  nothing found`. A find's `Next:` says how to search again, and the report's `fuzz` gains `seed`.
  With the same build, fuzz area, workers and `--tries`, the same seed repeats a search.
- **`strings().loneSurrogates()`.** Draws strings that may hold half a surrogate pair alone, as a
  cut, a `char` loop or a lenient decoder leaves one: the 2,048 surrogates come last in strings'
  order, and U+D800, U+DBFF, U+DC00 and U+DFFF are edges. A lone surrogate counts one toward the
  length, shrinks toward `a` and prints escaped, `"\ud800"`. Without it a string never holds one
  (decision 163).
- **`.ambient()` runs each try under a drawn default locale and time zone.** Java formats, parses
  and upper-cases with the JVM's defaults, so code that passes on one machine can fail on another
  set to Turkish or to Sydney time. `forAll(…).ambient()` draws, after the property's own values,
  a locale (`Locale.ROOT`, tr-TR, de-DE, ar or th-TH-u-nu-thai) and a zone from those `zones()`
  draws, sets both for the check and puts the JVM's own back after it. A failure shrinks toward
  `Locale.ROOT` and UTC and names the locale and zone it needs. Off unless asked; run such tests
  apart, as the defaults are the whole JVM's.
- **`numerals()` draws text that looks like a number, for code that parses one.** Mostly a whole
  number in decimal, a fraction one try in 4, shrinking toward `0`; one try in 8 text where parsers
  disagree: a sign or a point alone, `-0`, `00`, `1e5`, `0x1F`, `0X80000000`, `1L`, `NaN`,
  `Infinity`, ` 1 `, `1_000` and other scripts' digits. Provisional, as the list may grow
  (decision 154).
- **A health check warns when the same choices give another outcome, `nondeterministic`.**
  Shrinking, replay, pins and the corpus take a property's outcome to follow from its choices; a
  check that reads the clock, an identity hash code, or state an earlier try left behind breaks that
  quietly. Once the tries have passed, up to 10 of them run again from their own choices, and while
  shrinking every 10th candidate does, up to 10; another outcome prints a warning on stderr naming
  the try, what to look for and `.allow("nondeterministic", "why")`. The run passes or fails as
  before, and a seed draws the same tries. A check that collects or counts what it's given now sees
  up to 20 more calls.
- **`checkOrdering` and `checkEquals` check a comparator's and an `equals`'s contract.** A
  comparator that isn't a total order breaks sorting only on some inputs, and an `equals` whose
  `hashCode` disagrees loses keys in a `HashMap`. `forAll(domain).checkOrdering(comparator)` runs
  the property over three values the domain draws, `a`, `b` and `c`, as `reflexive`,
  `antisymmetric` and `transitive`, and warns when comparing isn't consistent with `equals`;
  `forAll(domain).checkEquals()` checks `reflexive`, `symmetric`, `transitive`, `hash` and `null`.
  One try in 4, `b` is drawn again from `a`'s choices, a separate value equal to `a`, which catches
  an `equals` without its own `hashCode`; one try in 4 it's drawn near `a`, one letter's case
  swapped, the next double or float along, or one of `a`'s choices moved, which catches an
  `equals` that ignores case but a `hashCode` that doesn't. `c` is drawn from `b` the same way.
  The case swap follows Unicode 16.0's letters on every JDK. The chain's settings and the domain's
  filters and edges apply, and a failure is pinned as `.example(a, b, c)` after `forAll(…)`, which
  `example` inserts as it does any pin (decisions 150, 151, 171 and 172).

### Changes

- **Fuzz keeps a compared constant alone.** A guided search noted both sides of each comparison
  its input reached, so the input's own side, different every time, crowded out the constant the
  code waits for. A comparison with a constant now notes the constant alone, and an input notes its
  first 64 comparisons rather than its last. On the fuzzing page's signed reader the search finds
  the bug in 518 to 1,709 tries, from 2,346 to 8,080.
- **fuzz with `--tries` and no `--for` searches each property once.** It searched round and round
  until stopped; now each property's search ends after exactly that many tries, with no time
  limit, and fuzz ends. The worker stops at the count itself, where it was told to stop up to a
  second late, so the count is exact.
- **Strings lean to more of the text that breaks code.** Beside the 50 edge characters, `strings()`
  draws letters whose case mapping changes their length or script (`ß`, `İ`, `ı`, `Σ`, `ς`, the
  Kelvin sign, `ſ`, `ﬁ`, `ǅ`), regex and template syntax (`$ { } ( ) [ ] . * + ? ^` and the
  backtick), digits other than ASCII's (`٠` to `٩`, `०`, `０`, `１`, `²`), the formula triggers `=`,
  `-`, `@` and `＝`, whole grapheme clusters (a family, a flag, a skin tone, a keycap) and look-alikes
  (`ᴮ`, `Ａ`, `ℌ`, Cyrillic `а`, Greek `Α`). A string's first edge is a formula trigger one time in
  8, and one time in 16 the whole string is one whose `hashCode` breaks code:
  `"polygenelubricants"`, `"f5a5a608"`, `"Aa"` or `"BB"` (decisions 143, 144, 147, 152, 155, 156
  and 159). Each is still plain characters in strings' order, so it shrinks toward `a` and a saved
  counterexample replays as before; a seed draws other strings than it did.
- **Numbers and bytes lean to more of the values that break code.** Whole numbers draw each width's
  most, least and one past, and 2^53 and one either side, one try in 16, where they're in range and
  not an end: `integers()` 127, 128, 32,768 and the rest, `longs()` and `bigIntegers()` up to 2^53
  + 1. `doubles()` and `floats()` draw, bounded or not, the amounts money code breaks on (`0.1`,
  `0.29`, `4.35` and others, each either way), rounding ties, the largest double below a half, 2^53
  and the next double, `MIN_NORMAL`, `1.0E7` and `0.001`. `decimals()` draws ties further along,
  just below a tie (`1.2499`), negative ties and, in Java, a negative scale (`1E+2`). `bytes()` draws
  invalid UTF-8: an overlong `/`, an encoded surrogate, a cut sequence, a stray continuation byte,
  the byte-order mark and a code point past U+10FFFF (decisions 145, 148, 149, 157 and 158). Saved
  choices decode as before but for bounded doubles, floats, decimals and bytes, whose edges add a
  choice or a kind; a seed draws other values than it did.
- **Times, dates and zones lean to more edges.** `times()` draws, one try in five, the times of day
  where 12- and 24-hour clocks and rounding break: 00:00, 12:00, 13:00 and the seconds before them,
  23:59:59, the day's last nanosecond, and the half millisecond and half microsecond either end of
  the day that round across midnight; a bound or `.every(…)` keeps only those it holds.
  `dateTimes()` and `instants()` draw their times as before. `dates()` adds the GPS and NTP
  rollovers, 1999-08-21 and 22, 2019-04-06 and 07, 2036-02-07, and 2038-11-20 and 21, to the class
  where 32-bit seconds turn, and `zones()` adds America/Sao_Paulo, where some days had no midnight.
  A saved `times()` choice from before replays as a different time, as the edge flag is a new
  first choice. The round-trip pattern gains a section on dates and times.

### Fixes

- **The docs install from Maven Central.** The README and the Install page said proptastic wasn't
  released and had you build it from a clone. They now add it from Maven Central and the
  `io.proptastic` plugin from the Gradle Plugin Portal, and say the command line comes with the
  Rust edition's first release, with how to build it until then.
- **A replay draws nothing new, even past a discarded corpus entry.** With `PROPTASTIC_TRIES=0`, as
  `proptastic run --replay` sets it, a corpus entry the check discarded with `assume` had its place
  taken by a random try, so a replay could run an input nobody kept. Now only the pinned examples,
  the saved counterexample and the corpus run, as decision 53 says.
- **`.exhaustively()` stops at 100,000 values.** A domain of 100,001 values ran every one of them,
  one more than the most decision 47 allows. It's refused now, naming the most, as a larger one is.
- **A flaky saved counterexample says it was the saved one.** A saved counterexample that failed,
  then passed when run again, printed `failed on try 0, then passed when that input ran again`, a
  try no one ran. It now prints `failed on its saved counterexample, then passed when it ran again`.
- **`example` pins a chain kept on one line.** google-java-format keeps a short chain on one line,
  `forAll(…).check(x -> {`, and `example` refused it, printing the line to paste. It now breaks the
  chain before the pin's place, as the formatter would, and puts a pin past 100 columns' `.via(…)`
  on a line of its own. `--remove` finds a pin wherever the formatter has since moved it, on one
  line or several.
- **The rerun line keeps the tries.** A failure found at try 6,865 of `PROPTASTIC_TRIES=20000`
  printed a `rerun:` line with its seed alone, which runs 100 tries and never reaches it. The line
  now keeps the tries, the profile and `require`'s certainty and incomplete settings when the run's
  environment set them: `PROPTASTIC_SEED=0x… PROPTASTIC_TRIES=20000 ./gradlew test --tests '…'`,
  or `--tries=20000` on the `proptastic run` line.
- **A `dates()` written inside a `flatMap` no longer slows every try.** Each `dates()` was a new
  domain, and a domain works out its calendar edges the first time it draws, about 1.5 ms for the
  201-year window, so one built afresh on every draw paid that on every try. `dates()` is now one
  domain, worked out once, and any date domain's first draw takes a third of the time it did. What
  each seed draws is unchanged.
- **A budget that runs out before every value ran says no more than that.** `.exhaustively()`
  printed "passed every value" when the budget stopped it short. It now prints only the budget's
  note on stderr, how many of the values passed before it ran out.
- **`explain` counts the corpus where `PROPTASTIC_CORPUS` puts it.** Its corpus fact read the
  default folder whatever the variable said, as `corpus` already didn't; the CLI, Gradle and Maven
  now pass it through.
- **`proptastic fuzz` shows what a quick find reached.** A search that found a counterexample in
  its first second said `FOUND` with no `PROGRESS` before it, so the CLI showed 0 branches. The
  worker now sends one more `PROGRESS` just before `FOUND` (decision 70).
- **`ibans()` says where a failure can stop.** Its catalogue entry and Javadoc said every failure
  shrinks to `NL54AAAA0000000000`. Shrinking never raises a choice, so one that lowers to German
  first stops at `DE36000000000000000000`, about one seed in 13; both now say so.
- **A property whose saved counterexample fails again has its manifest line.** The line was written
  after the saved counterexample was replayed, so one that failed again left the last run's line in
  place, or none. It's now written once the pinned examples pass, before any replay or try
  (decision 29).
- **Excel 1900's serial 0 is no date.** Read back, it gave 31 December 1899, against decision 85,
  which lists it among the serials no real date gives. A serial before a system's first day now
  gives none.
- **A list whose failing element follows a long first one shrinks to that element.** When the first
  element has no flag of its own, as a path's first name hasn't, deleting it alone or lowering it
  can leave a shortest failing list out of reach. Once its other passes are stuck, the shrinker now
  deletes an element's value with the flag that starts the next, the elements after it moving up
  (decision 166).

### Internal

- **The tests of what a Gradle worker prints pass in any runner.** Three tests read the task name
  and rerun line Gradle's test worker gives, and failed where another runner ran them, such as
  mutastic's worker. They now run their code in a Gradle worker of their own (`GradleWorker`), so
  they check the same thing wherever they run.
- **mutastic runs on proptastic's own code.** A baseline of the mutants the library's tests miss
  today is in `.mutastic/baseline.yaml`. A pull request fails on a new miss on the lines it
  changed; every night two of 32 shares run, covering every mutant in 16 nights, and every week the
  whole run, on a machine of the project's own, is held to its floor and prunes the baseline
  (`.github/workflows/mutants.yml`, `scripts/mutants-week.sh`).
- **The tests come in two tiers.** A unit test starts no child process, opens no network
  connection and never waits on the wall clock; it may read checked-in fixtures and write under a
  temp dir or the build directory. `just test` runs those, and `just integration` the rest, from
  `src/integrationTest/java`. A test in each module, `UnitTierTest`, follows each unit test's calls
  and fails one that can reach a process, a socket or a sleep, naming the path to it. CI and
  coverage take both tiers, and mutastic's runs take both through one `allTests` suite.

## 1.0.0 (5 Dec 2026)

### Additions

- **A run lists the properties it found.** Each `check` records its property as it starts in
  `build/proptastic/properties.json` (`target/proptastic` under Maven), one JSON line each: its id,
  class, method, signature, corpus key, domains, seed and where the seed came from, tries, time
  budget and profile. No build tool can tell a property from a plain test, so this is how mutastic
  and other tools find them. Test JVMs running at once take turns writing it, and a mutant's run
  (`PROPTASTIC_EVENTS=false`) writes none.
- **Docs that start from the bug.** A docs site, in `docs/`: its landing page opens with a bug a
  hand-written test misses, then says what a property is. "A bank account" builds one property up
  in four steps, from a single transfer to an invariant checked after every operation, and shows
  the failure proptastic prints, `pin it:` line included. The build compiles and runs every
  example, and fails if a page's code or failure output drifts from what the code prints.
- **Docs on domains and the common patterns.** "Domains" says which values a property draws,
  from bounded numbers to records built with `domain(…, Trade::new)` and a choice of kinds with
  `oneOf`. "How values are drawn" says how often each domain draws what, how to change it, what
  can't be changed yet, and what a seed and shrinking do with it. A page for each pattern (round
  trip, idempotence, invariant, commutativity, conservation, compare with a reference and
  metamorphic) gives the problem it solves, a short example, the failure proptastic prints, and
  when to reach for it. The build runs every example, checks each failure shown, and measures
  each share the drawing page states. The overview pictures the inputs as a grid, and what example
  tests, properties and proofs each check of it; a references page lists the papers behind the
  patterns and shrinking.
- **A guide to proptastic in each test framework.** "With your test framework" gives the Gradle
  and Maven setup, the smallest property and the failure each build tool prints, for JUnit 5,
  JUnit 4, TestNG, Kotlin with JUnit 5, Kotest, Spock and a plain `main`. Its "Not yet" list says
  what has gaps still: a Kotest rerun line runs the whole spec, a check in Spock's `expect:` is
  printed inside Spock's own report, and a plain `main` has no rerun line.
- **Install and Quickstart pages.** Install says how to add proptastic to a Gradle or Maven build
  and, until it is on Maven Central, how to build it from a clone: `just install` puts the jar in
  your local Maven repository. Quickstart runs a property on a small project, reads its failure,
  pins the input it found and fixes the code, and every run it shows is captured from a real one.
  Each step has an AssertJ tab beside JUnit's assertions, with the failure AssertJ prints.
- **A Settings and environment page.** It lists every setting with its system property,
  environment variable, what it takes and its default, and says which wins and how to pass one
  under Gradle and Maven. It's generated from the table the library reads its settings through,
  so it can't drift from the code, and a page that names a setting that doesn't exist fails the
  build.
- **Every setting has an environment variable.** `PROPTASTIC_TRIES`, `PROPTASTIC_SHRINK`,
  `PROPTASTIC_REPLAY`, `PROPTASTIC_DIR`, `PROPTASTIC_CORPUS`, `PROPTASTIC_CORPUS_RECORD`,
  `PROPTASTIC_BUDGET`, `PROPTASTIC_EVENTS`, `PROPTASTIC_MUTANT` and `PROPTASTIC_CORPUS_MATRIX` join
  the five there were, each named after its system property, which still wins over it. Gradle
  passes its environment to the tests but not its `-D` properties, so under Gradle this is how a
  run changes a setting: `PROPTASTIC_TRIES=1000 ./gradlew test --rerun`.
- **Stateful testing.** `steps(Accounts::new)` names the steps that can be taken on a state, each
  with a domain for its arguments, `.when` gives a step a precondition, and `.invariant` names what
  holds after every step; `forAll(steps).check()` draws runs of them, takes them on a new state each
  try, and checks every invariant after each. A failure names the invariant that broke and the step
  after which it broke, lists the shrunk steps, and pins them with `step(name, arguments…)`. Steps
  can be records instead: `steps(start, any(Operation.class), apply)` prints and pins each as its
  record. The docs' guide is Stateful testing.
- **A property can follow a model.** `.follows(model, answer)`, in place of `.check`, asks a model
  for every try's answer and fails where the code's differs, shrinking to the smallest input where
  they part. A model is any program that speaks one line of JSON per line: `lean(project,
  executable)` for a Lean model built with `lake build`, which can name the theorems it proved, or
  `command(…)` for any language. A pass fails too when one of the model's outcomes never came up,
  unless `.unreachable(outcome, reason)` says why it can't. The guide is "Follow a model".
- **A stateful test can follow a TLA+ spec.** `.follows(spec(name, graph, variables, within))`
  checks after every step that the step the code took is one the spec allows from the state before
  it, reading the state graph TLC dumped. The spec keeps a `last` history variable, so a step the
  code silently drops is caught; a state outside the constants TLC checked is counted as having
  left the model, and every action of the spec must come up. The guide "Follow a model" shows it.
- **A guide from design to code.** "From design to code" takes a trading desk from five candidate
  designs to tested Java: TLC compares the designs and finds check then execute's breach, a lock
  stranded by a crash and reservations that leak without leases; Lean proves the calculation the
  chosen design needs; a stateful test follows the TLA+ spec and a property follows the Lean model,
  catching a planted race and an off-by-one; and mutastic checks the tests. TLC's verdicts and the
  Lean proofs run in the build, pinned, and the page is checked against what they print.
- **A spec needn't keep `last` to be followed.** A stateful test following a TLA+ spec needs each
  step to say which action it was and for what, and a spec had to keep a `last` history variable
  for that. `io.proptastic.tla.Followed` now writes a module that extends the spec and adds it, so
  the spec stays as its design wrote it: run TLC on that module, and `spec(…)` reads each edge's
  action from `last`. A spec that keeps `last` itself works as before.
- **A guide from code to design.** "From code to design" starts from an inherited trading desk
  whose example tests pass, and backs a TLA+ spec out of it, choosing what to model and what to
  leave out. A stateful test shows the code follows that spec as it was written, with proptastic
  adding `last`, so TLC's breach (80 → 95 → 110) is the code's. The fix, reserve with leases, is
  tested against the design: the old desk fails, shrunk to `reserve("A"), reserve("B")`, the fixed
  one passes, and the pinned race runs on every build.
- **Models have a standard place, and are named without a path.** TLA+ specs go in `models/tla` and
  a Lake project in `models/lean`, at the top of the project. `spec("Reserve", …)` reads the graph
  TLC dumped, `models/tla/Reserve.dot`, and `lean("Trading")` runs `trading`, the program Lake built
  in `models/lean`. `PROPTASTIC_MODELS` moves the directory, and a path still works. "Follow a
  model" shows where each file goes.
- **A guide to finding a deadlock.** "Finding a deadlock" starts from a desk that hangs every few
  weeks: it backs a TLA+ spec out of a move that locks two books in the order it's given them, and
  TLC's deadlock check finds the two-step trace, drawn as a timeline. The fix locks in one order,
  and TLC checks it on every build. Then proptastic runs the real desk's moves on two threads,
  steps generated from a `@StepBuilder` interface, with `.threads(2)`: it finds the deadlock on the
  old desk, names the locks each thread holds and waits for, and pins the moves with
  `thread(BookingStep.move(…))`; the fix passes, with TLC's trace pinned beside it.
- **Colour where it's rendered.** On the test's own terminal, in IntelliJ IDEA's JUnit runner, and
  anywhere `FORCE_COLOR` is set, a failure and a follow's pass are in mutastic's colours: red only
  on the word that says something failed, the input bold, what to copy in cyan. `NO_COLOR` and
  `TERM=dumb` turn it off, and an agent or mutastic always reads plain text. Gradle and Maven stay
  plain unless `PROPTASTIC_COLOR=always`, since they write the same text into their reports.
  Stripped of colour, the text is what it was.
- **Steps from an interface, typed.** Mark an interface of steps `@StepBuilder` and proptastic's
  annotation processor writes `BankingSteps`, with a typed method for each step
  (`BankingSteps.steps(Accounts::new).deposit(people(), amounts())`), and `BankingStep`, which pins
  one (`.example(BankingStep.deposit("alice", 1L))`), as a failure's `pin it:` line now writes it.
  A renamed step, or one whose arguments change, then fails to compile rather than at run time.
  Hand-written steps are unchanged; "Stateful testing" shows both, and when to pick which.
- **A guide to concurrency.** "Concurrency" tests an account whose withdrawal checks and takes
  under its lock, but lets it go between: the single-threaded tests pass, and `.threads(2)` finds
  two withdrawals paid from one balance, shows the interleaving, pins it, and passes on the fix.
- **Steps on threads.** `forAll(steps).threads(2).check()` runs a stateful test's steps on two
  threads sharing one state. One thread runs at a time, and proptastic switches only at points it
  sees: before each step, and before each `lock(name)` is taken, a `ReentrantLock` it schedules.
  Each try runs every schedule with up to two preemptions, fewest first, so the bad interleaving
  is found every run and the same seed prints the same report. A run fails on a deadlock, named
  lock by lock; on a thread stuck on something proptastic doesn't schedule; on an invariant broken
  after the threads' steps; on a step's own failure; or when no order of the steps, one at a time,
  gives what the threads saw with `record(…)` (linearizability). The failure shows the
  threads side by side, a column each, with the locks and answers in the order they happened, and
  pins each thread's steps with `thread(…)`: generated steps as their typed calls,
  `thread(BankingStep.withdraw(60L))`. Where colour is rendered, the columns' headings and the
  locks' names are bold, and a deadlock or a set of answers that fit no order is red.
- **A pass on threads says what it searched.** `.threads(n).check()` prints a line when it passes:
  how many runs, the schedules it ran (`every schedule with up to 2 preemptions: 4,812`), and what
  it checked on each, then how sure it is of runs drawn as these were. A run that reached the cap
  of 1,000 schedules claims only the preemption bounds it searched in full.
- **The `how sure:` line says where it's explained.** The first `how sure:` line a run prints is
  followed by `why:` and the address of the guide "How sure is a pass?", once a run, so it's said
  without repeating under every property. `PROPTASTIC_EXPLAIN=1` prints the long form under each
  line: how many tries or runs were counted and which weren't, how the bound is worked out (the
  rule of three), and what "drawn this way" covers and doesn't, such as values the domains never
  draw.
- **A guide: How sure is a pass?** One leap-year rule with a bug in it, run with 10, 100 and 1,000
  tries as the bound falls from 26% to 0.3%, then with 10,000 tries that find the bug, a domain
  that never draws it, a model that names the rule's cases, and every year. Each step is a run the
  docs build makes, and a picture of the years it drew.
- **Strings a regular expression matches: `strings().matching("[A-Z]{3}-\\d{4}")`.** For a format
  of your own: each alternative is as likely as another, a repeat is its least and about 7 more,
  and each character is as likely as another its class holds, so a counterexample shrinks to the
  first alternative, the fewest repeats and the plainest characters, `"AAA-0000"`. Lookaround, back
  references, boundaries and flags limit a match without drawing a character, so they're refused,
  named. Every draw is checked with `java.util.regex` (decision 42).
- **A step a spec doesn't allow says what it did to the spec's rules.** Under `allowed` and `did`,
  `differs reserved 15 → 30 · status[B] rejected → approved` names just the variables the code got
  wrong, amber in colour. Then, where the spec's config names INVARIANTs, which the code's state
  keeps and breaks, `keeps   invariants Within, Accounted` or `breaks  invariant Within: position <=
  Limit, with position = 110, Limit = 100`, as TLC evaluates them with the code's state as its only
  initial state. Set `PROPTASTIC_TLC` to TLC's `tla2tools.jar` for it; without it, the failure
  says the invariants weren't checked. It runs once, for the failure shown, and never for a mutant.
- **In Kotlin, `.with(Line::quantity, d)` names a data class's property.** `any(…)` drew a data
  class, but `.with(…)` named only a record's accessor, as a Kotlin property reference reaches Java
  as a lambda that hides its name. A new jar, `io.proptastic:proptastic-kotlin`, has the extension,
  taking Kotlin's own `KProperty1`, so a renamed property breaks at compile time; the library's jar
  still needs no Kotlin. `just install` installs both (decision 44).
- **Health checks: a run says when its domains draw what the check can't use.** Over its first 100
  random tries, a run fails if more than 3 in 4 tries are discarded or filters reject more than 3
  in 4 of the values they draw (`filter`), or if more than 1 in 4 draws take over 10,000 choices
  (`large`), with what to do; drawing that takes over a second only warns (`slow`).
  `.allow("filter", "why")` says a check is fine for a property, and it isn't made (decision 46).
- **A failure says which values didn't matter: `fails for any: bobHas`.** After shrinking, each draw
  is drawn afresh 20 times, the others held; one that still fails the same way every time is named
  in a fact after the counterexample, so the bug lies in the rest. The bank account page's
  failure says bob's balance played no part in its fee bug (decision 60).
- **The manifest says where each property starts.** Each line of `properties.json` gains `at`,
  the file and line where `forAll(…)` was called, such as
  `{"path": "com/example/SortTest.java", "line": 15}`, so a tool can select a property by its
  line and find the chain to pin an example in.
- **`.exhaustively()` runs every value of a small domain, once each.** In place of random tries, a
  property over a few values, an enum, a bounded number, a boolean, checks them all, the simplest
  first, and a pass says so: `aFeeIsNeverMoreThanALotEach passed every value, all 40`. Draws with
  more than 100,000 values are refused, and `require` is exact over every value. A random pass over
  draws with no more values than its tries says so: `this draws 40 values: .exhaustively() checks
  them all` (decision 47).
- **`require(10, condition, "label")` fails a run that rarely draws what it must.** It counts a try
  as `classify` does and asks that at least 10% of tries hold the label. A run fails only when its
  tries make sure the share is lower; while unsure it draws more, up to 16 times as many, and
  passes if still unsure. The failure names each label too rare, its share and what was asked, with
  the `classify` table and a hint on drawing it more often (decision 45).
- **Events say which run wrote them, and how sure a pass is.** Each event gains `run`, the test
  process's stamp, and `started`, when its property started, so a tool can tell this run's events
  from the last without trusting a file's time. A pass's event gains `howSure`, the numbers its
  `how sure:` line is worked from, and a pass that followed a model or a spec gains `model` and
  `outcomes`, each outcome with its count, so the CLI's `explain` can say all of it from the event
  (decision 61). A follow whose outcome never came up no longer leaves a pass's event behind.
- **`target(score)` climbs toward the inputs that score highest.** Some counterexamples sit at the
  far end of what's drawn, where random tries rarely go. From a quarter of the way in, each try
  takes the best-scoring try so far and changes one to three of its choices, keeping what scores
  higher. A basket total of 15,000 cents, which random tries reached from none of 40 seeds, is
  reached from some; several scores climb at once, each with a label (decision 62).
- **A rerun line in the CLI's words: `PROPTASTIC_COMMANDS=proptastic`.** The proptastic CLI sets
  it on every build it starts, and a failure's `rerun:` line is then
  `proptastic run --only='com.example.SortTest#sortKeepsSize()' --seed=0x…`, the property's id as
  `properties.json` has it, which reruns that property on any build as typed. Without it, or with
  any other value, the line is the build's own, as before (decision 63).
- **A saved counterexample has an id: `c4f1a2b9e`.** `c`, for counterexample, and 8 hex digits of
  the SHA-256 of the property's id and the choices it saved, so the same counterexample has the
  same id on every machine. Counterexamples are saved under `build/proptastic/counterexamples/`,
  each file holding its id as `id=`, and the `property-failed` event holds it as `id`; the CLI's
  `example ID` will pin a counterexample by it (decision 52). The id is made once, when the
  counterexample is first saved, and kept whenever the same choices are saved again, so a replay,
  a renamed test whose file moved with it, or a later form of the file never changes an id a pin
  or a proposal names (decision 67). Each line of the file ends with a line feed on every
  platform, and a file whose choices don't follow the contract's grammar is ignored.
- **An agent finds races in plain code: `-javaagent:proptastic-agent.jar=com/example/`.**
  `.threads(n)` switched threads only between steps and at `lock(…)`s. The optional
  `proptastic-agent` jar rewrites the packages you name as they load, so a run switches before
  their field reads and writes, at their monitors and locks, around `wait` and `notify`, and before
  their concurrent calls: a lost update, a class guarded only by `synchronized`, a forgotten lock, a
  deadlock through monitors and a `wait` without its loop are found, `paused before it writes
  Counter.count`, `monitor of Transfers.london`. It needs JDK 24 or later in the test JVM
  (decision 65).
- **The contract says how `proptastic run` answers a tool or an agent.** Under `--format=jsonl`, a
  `run-started` event, each property's event, then `run-finished` with the counts, what didn't
  run, the warnings and each setting the build beat; both are new reasons of
  `proptastic.events/v1`. Under `--format=agent`, `output.agent`: the verdict first, `note:` lines,
  then each failure fenced as data with what to run, as the library's agent output and mutastic's
  are. Decision 73 says it, with the `!` line for a setting the build's own system property beat.
- **A README.** The repository's front page says what proptastic is, shows a property and the
  failure it finds, and how to install it; its property and failure are held to the build as the
  docs' pages are.
- **The manifest says which task ran each property.** `properties.json` gains `task`: a Gradle
  test task's name, `test` or `docsTest`, Maven's `test` under Surefire or `verify` under Failsafe,
  so `proptastic run` runs a property under the task that runs it.
- **The contract has proptastic's own report.** `run` and `fuzz` take `--report=json`, `html` or
  `sarif` (by default json and html), into `report/` in proptastic's directory, apart from the
  build's test report (decision 76). Its JSON is `proptastic.report/v1`: the run, and each
  property's verdict, event, saved counterexample and corpus, with what changed since the last
  report.
- **Concept pages for a run.** What a property is, Domains and choices, Reading a failure, Which
  values mattered and How a run works are new; Shrinking and Seeds and replay are rewritten, with
  shrinking before and after, a flaky failure, a pinned example that fails, a value with no source
  form, a refused seed and the CLI's rerun line, each held to a run.
- **A pass keeps the smallest input that reached each outcome.** A property that follows a model
  writes, for each outcome in its event, `smallest`: the shortest input, as shown, that the model
  answered with that outcome. `proptastic explain PROPERTY OUTCOME` shows it beside the outcome's
  share of the run (decision 57).
- **Concept pages for the run-level tools.** Classify and require, Health checks, Targeted tries,
  Every value, and Profiles and budgets each have a page, with the `large` health check, the
  `.exhaustively()` hint and its refusal held to a run; How values are drawn keeps the
  distribution and the tools on a domain.
- **Pages for what a run keeps.** Counterexamples and ids, and The corpus, are concept pages;
  Files a run leaves and Schemas are reference pages, showing a counterexample file, a corpus
  entry, the manifest and an event as one run wrote them. The site serves the schemas at
  `/schemas/<name>/v1.json`, read from the contract.
- **Stale corpus entries that still decode can be kept.** With `PROPTASTIC_CORPUS_REKEY=true`, a
  run writes each stale corpus entry again under the property's domains as they are now when its
  choices still decode the same: drawn in order, each under the bound it was found with, none left
  over, and no filter rejecting it. One that doesn't stays stale. `proptastic corpus --prune` sets
  it, then drops what stayed stale (decision 58).
- **Reference pages for the library.** Failure output has every rule a failure follows, each shown
  as proptastic prints it; Errors has what the library refuses and why; Vocabulary and Editions are
  read from the contract; and a Glossary defines each word with where to read more.
- **`proptastic fuzz` is coverage-guided when its worker runs.** Decision 56 now says the CLI
  starts the worker on the project's test class path with the agent adding coverage to `--cover`'s
  packages, counts branches reached over branches loaded, and runs `--workers` at once; otherwise
  it runs rounds of the build and says why on its first line. An input that hangs exits 3
  (`input-hung`). The worker keeps what a search kept in `.proptastic/fuzz/`, beside the corpus,
  so the next search of a property starts from it, even after a clean, and the report gains
  `fuzz`: its time, tries, branches, inputs kept, hangs and crashes.
- **Migrating from example tests, Kotlin, and the agent jar.** A guide turns a parameterized test
  into a property that keeps its cases as examples and shares them through `@FieldSource`; a
  Kotlin guide says what's the same and what `proptastic-kotlin` adds; and the agent jar has a
  reference page of its own.
- **An API reference.** Every public type a property is written with has a page, written from its
  own doc comments by a doclet, as mutastic's is; the build fails while the reference and the
  comments disagree, or while a public type or member has no comment.
- **Ctrl-C stops `fuzz` and `run` cleanly.** The contract now says `run` exits 130 when Ctrl-C
  stops it, as `fuzz` does, and `fuzz` stops its search, says what it searched and keeps the
  corpus. `PROPTASTIC_TERM_PROGRESS` says whether `fuzz` shows its progress in the terminal's tab,
  over what the terminal says of itself.
- **A catalogue of the domains.** Each domain's page entry says what it draws, what it shrinks
  toward and how often it draws what, measured from the code by a test the build runs, not typed.
  Each table's rows are slices of the draws that add up to 100%, and averages sit beside it.
- **Troubleshooting and a FAQ.** Troubleshooting is arranged by what you see: a build that ran no
  properties, a counterexample Gradle doesn't show, an ignored setting, a failure that won't come
  back, a refused seed, a run that stops; the FAQ answers what people ask first.
- **Running in CI.** A guide to properties on every pull request with the `pr` profile, the corpus
  cached between runs, and what a failure left kept, with a workflow for GitHub Actions, GitLab CI
  and Jenkins, each a file the page is held to.
- **Docs: the command line's reference.** A page for each of `run`, `fuzz`, `explain`, `example`
  and `corpus`, and one for the environment and exit codes, written from the CLI's own
  declarations (proptastic-rs's `docs/commands.json`, pinned by `scripts/pin-cli.sh`), and a page
  for each of its error codes, from the contract. `CommandLinesTest` holds every `proptastic …`
  line the pages show to those declarations.
- **The command's pages show what it prints.** Each command's reference page shows its output on a
  sample project, and each command error a command that stops with it and what it says: the
  command's own docs' captures and the contract's cases, read at the commit the docs pin, where
  the command's tests hold each to a real run.
- **Guides to the proptastic command.** Keeping an example, Searching longer and Keeping the corpus
  show `example`, `fuzz` and `corpus` at work; the Quickstart runs its property with `proptastic
  run`, How sure is a pass shows `explain`'s card, and Seeds and replay the command's own rerun.
- **Searching longer in CI.** Running in CI gains a nightly search with `proptastic fuzz`, for GitHub
  Actions, GitLab CI and Jenkins, each installing the command at the commit the docs describe, and
  says why CI proposes an example rather than pinning it.
- **Coding agents, and With mutastic.** A section for coding agents says what one reads when a
  property fails, with `PROPTASTIC_AGENT` or `--format=agent`, and what stays a person's, with pages
  for Claude Code and other agents; With mutastic says how the two work together.
- **Troubleshooting the command, by exit status.** What 1, 2, 3, 4 and 130 mean when the proptastic
  command exits with them, and what to do, each linking its errors' codes.
- **Coverage-guided fuzzing, explained.** A concept page says how `proptastic fuzz` searches, what it
  keeps and what it claims; the agent jar's reference gains its coverage mode, and Files a run
  leaves the search's kept inputs and hangs.
- **A word can be provisional.** The contract marks a word `"status": "provisional"` when its form
  isn't settled: it may change in a minor release without a deprecation, and the vocabulary page
  and the domains catalogue say so beside it. It stays provisional until every edition has it
  (decision 83). `.inZones(…)` will be the first, until the zones module settles how a wall time a
  zone skips or repeats is drawn.
- **Dates: `dates().atLeast(a).atMost(b).excluding(SATURDAY, SUNDAY).excluding(holidays)`.** A
  `LocalDate` in 1900 to 2100 unless bounded. `.excluding` takes days of the week, a set of dates or
  a predicate, and `.on(…)` keeps only the days of the week given; the days they allow are listed
  once and drawn by index, so nothing is filtered away and no shrink lands on a day left out. About
  one try in five is a calendar edge: a leap day, a month end, the ISO week-year's seam, a quarter
  end, and the days a business calendar turns on. A counterexample shrinks toward Monday 1 January
  2001, or the allowed day nearest it, and a failure only leap days cause shrinks to 29 February
  2000. A pin line spells a date `LocalDate.of(2000, 2, 29)` (decisions 79 and 80).
- **Times, date-times, instants, durations and offsets.** `times()`, `dateTimes()`, `instants()`,
  `durations()` and `offsets()` draw `java.time`'s own types, bounded by the same words as numbers.
  A time is a whole second most tries and has a fraction one try in 8, shrinking toward midnight,
  the fraction first; a date-time is a date as `dates()` draws it, edges and all, then a time on
  it; an instant is one in UTC. Durations are signed, with edges at zero, a nanosecond, a second,
  23 hours, a day and 25 hours; offsets are whole minutes from -18:00 to +18:00, with UTC, the half
  and quarter hours and the extremes as edges. `.every(Duration.ofMinutes(15))` keeps times on a
  grid from midnight, and `.inZones(offsets())`, provisional, places a date-time in a zone. Pin
  lines spell each as source: `LocalTime.of(9, 30)`, `Duration.parse("PT25H")` (decision 81).
- **`any(…)` draws every primitive, dates and times, and primitive arrays.** A record with a
  `byte`, `short`, `char`, `float`, `BigInteger`, `byte[]` or a `java.time` component was refused
  as `no domain for …`; each is now drawn from its own word, so
  `.with(Trade::tradeDate, dates().excluding(SATURDAY, SUNDAY))` reaches a date component. Pin lines
  spell each as source, `(byte) -1`, `'a'`, `1.5f`, `new int[] {1, -1}`, and a model's JSON
  writes a date or a time as its ISO 8601 text (decision 84).
- **Decimals and UUIDs: `decimals().places(2)` and `uuids()`.** A `BigDecimal` is drawn as a scale,
  up to `.places(n)`, 10 unless said, then an unscaled value in one 64-bit choice, so a
  counterexample shrinks toward fewer places, then toward zero; bounds that need a wider unscaled
  value are refused, naming the limit. About one try in five is an edge: zero at the most places, a
  tie ending in 5, and one value at two scales, `1.0` and `1.00`. A UUID is version 4 or 7, valid
  by construction, with the nil and max UUIDs as edges, shrinking toward
  `00000000-0000-4000-8000-000000000000`. `any(…)` draws both (decision 82).
- **Spreadsheet serial dates: `dates().inSerials(Serial.EXCEL_1900)`.** The `serials` module, in
  the core jar as `io.proptastic.serials`, draws dates or date-times as serial numbers in Excel's
  1900 system, its 1904 system or OLE Automation's, so business days, grids and calendar edges
  carry over, and a counterexample shrinks to the anchor's serial, 36892.0. It adds the serials no
  real date gives where the range reaches them, Excel 1900's 0 and fictitious 60 first, and OLE
  Automation's negative values, whose fraction counts forward. The contract pins golden serials,
  checked against Microsoft's documentation (decision 85).
- **A guide to dates.** "Dates" starts from the leap-day, day-366 and week-year bugs and shows how
  `dates()` finds them: the calendar's edges, business days by construction with `.excluding` and
  `.on`, the properties a business calendar keeps, settling at T+1, a clock that goes backwards,
  and spreadsheet serial dates with `.inSerials`. "Domains" gains a type from another library:
  Joda-Time's dates mapped from `dates()`, and Joda-Money's amounts drawn as minor units, the
  recipe for money with a currency.
- **Floats: `floats()`.** A `float` drawn by `doubles()`'s laws in its own range, so
  `Float.MAX_VALUE` is an end rather than an infinity a rounded `double` lands on; `any(float.class)`
  draws from it. Unbounded, both float domains now also draw `-0.0` and the smallest subnormal,
  among `NaN` and the infinities one try in 16 (decision 88).
- **Byte strings, and base64 and hex: `bytes().inBase64()`.** `bytes()` draws a `byte[]`, sized as
  a list is, each byte 0x00 the simplest, with empty, all-zero and all-0xFF arrays as edges;
  `any(byte[].class)` draws from it. `.inBase64()`, or `.inBase64(encoder)` for the base64 your
  code speaks, and `.inHex()` draw the bytes as text, always their canonical encoding, so a shrink
  stays valid; `.nonCanonical()` draws what a strict decoder must refuse, such as non-zero pad bits,
  which Java's own decoder takes (decision 88).
- **Integers of any size: `bigIntegers()`.** A `BigInteger`, -2^127 to 2^127-1 unless bounded, the
  range Rust's `i128` has, so the editions draw the same values. A value past 64 bits is written as
  several 64-bit choices, the most significant first, so saved counterexamples, the corpus and ids
  are unchanged, and a failure past 2^100 shrinks to exactly 2^100. `any(BigInteger.class)` draws
  from it, where it stopped at a `long`'s range (decision 87).
- **Guides to types only some languages have, and to formats.** "Types only some languages have"
  shows what each edition draws, from the contract's scalar table, with what to use where a
  language has none, and tests an unsigned 64-bit value in Java with `bigIntegers()`. "Formats"
  shows base64 and hex that stay canonical as they shrink, a decoder that accepts text it should
  refuse, and colours and locales built from the general words.
- **How many draws tell which values mattered is a setting.** After a failure shrinks, each value is
  drawn afresh 20 times to see whether the failure depends on it; `PROPTASTIC_REDRAWS` changes how
  many, and `0` turns the check off, so no `fails for any:` line is printed.
- **Region zones, the `zones` module.** `zones()` draws a `ZoneId` from a list the contract pins, UTC
  first. In `.inZones(zones())`, about one try in five lands a second, an hour or a day either side
  of one of the zone's transitions, found from its rules, and a wall time the zone repeats takes its
  later offset as a choice; a pin line of the later says `.withLaterOffsetAtOverlap()`. A failure
  that drew a region zone names the tz database's version, `tzdb: 2026e`, its counterexample file
  keeps `tzdb=`, and a replay under another version says so on a `!` line (decision 91).
- **`.excluding(…)` on every domain: `integers().excluding(0)`.** It leaves out the values named,
  told apart by `equals`. Whole numbers, `elements(…)` and dates step over them by index, so none
  is drawn, nothing is thrown away and a counterexample shrinks past them (`integers().excluding(0)`
  shrinks to 1); any other domain rejects one as `filter` does, and the discard health check counts
  it. A domain left with no value is refused when it's built (decision 92).
- **Internet values, the `internet` module (provisional).** `ipAddresses()`, `domains()`, `emails()`
  and `urls()`, in the jar `io.proptastic:proptastic-internet`, each drawn by construction in a
  profile it names: RFC 1123 host names, emails both RFC 5322's dot-atom and HTML accept, and URLs a
  WHATWG parser leaves as they are. A failure shrinks to `0.0.0.0`, `a.com`, `a@a.com` and
  `https://a.com/` (decision 94).
- **A domain can say how to write its values as source.** A counterexample holding a type
  proptastic can't write, such as Joda's `Money` or a class of your own, pinned only by seed:
  `pin it: .seed(0x5eed)  // no source form for this input`. `.writtenAs(…)` on its domain says
  how, `money().writtenAs(amount -> "Money.parse(\"" + amount + "\")")`, so the pin line reads
  `.example(Money.parse("USD 0.01"))`, also inside a record or a list. It draws exactly as the
  domain does, so no seed or corpus entry changes (decision 95).
- **Named alphabets, and strings that aren't blank or span lines.** `strings().from(…)` takes
  several alphabets, and eight common ones have names: `DIGITS`, `HEX_DIGITS`, `LOWERCASE`,
  `UPPERCASE`, `LETTERS`, `ALPHANUMERIC`, `PRINTABLE_ASCII` and `WHITESPACE`, as in
  `strings().from(LETTERS, DIGITS)`. `.nonBlank()` draws text with a character that isn't
  whitespace and `.singleLine()` text with no line break, both built so rather than filtered, so
  no try is discarded (decision 96).
- **`.proptastic/` ignores a search's inputs for you.** The first time proptastic makes the
  `.proptastic/` folder, it writes a `.gitignore` there listing `fuzz/`, so the inputs a search
  keeps aren't committed by accident, while the corpus and `proposals.yaml` stay where git sees
  them. A `.gitignore` already there is never touched (decision 97).
- **Identifiers with a check, the `identifiers` module.** `luhnNumbers()`, `ibans()`, `isins()` and
  `isbns()` draw a body by construction and then its check digits, so every value, and every value
  a failure shrinks to, passes its check. `.mistyped()` changes one character so the check catches
  it, for a validator's other side. IBANs come from countries whose account numbers carry no check
  of their own (decision 98).
- **A cap on the inputs a search keeps.** `.proptastic/fuzz/` grew with every search. A property
  now keeps at most 1,000 inputs there, or as many as `PROPTASTIC_FUZZ_KEEP` says, and past that
  a search drops the least useful first: those that reached nothing new, then those that first
  reached the fewest features (decision 99).
- **Installing the command.** The Install page shows the one line that installs the `proptastic`
  command from its first release, `curl -fsSL https://proptastic.io/install.sh | sh`, or
  `irm https://proptastic.io/install.ps1 | iex` in PowerShell, with where it puts it and the
  settings it reads. The site serves both installers, pinned from proptastic-rs with the command's
  docs.
- **Statistics say how big the values came out.** Under the `classify` table, a `sizes` table gives
  the 50th, 90th and 99th percentile sizes of each list, set, map, string and byte string a run
  drew, and of those inside them (`strings in basket`), and the events carry them as `sizes`. A pass
  prints them with `PROPTASTIC_STATISTICS=on` (decision 100).
- **A failure's rerun line can name a build plugin's task.** `PROPTASTIC_COMMANDS` takes a build
  plugin's command and its option prefix as well as `proptastic`, so under the Gradle plugin a
  failure reruns as `./gradlew proptasticRun -Pproptastic.only='…' -Pproptastic.seed=0x…`, and
  under the Maven plugin as `./mvnw proptastic:run -Dproptastic.only='…' -Dproptastic.seed=0x…`
  (decision 102).
- **A Gradle plugin runs the properties with no native CLI.** `plugins { id("io.proptastic") }` sets
  each setting in `proptastic { }`, or a `-Pproptastic.<name>` over it, as its variable on every test
  task, which runs again when one changes. `./gradlew proptasticRun` runs the properties through the
  build's own test tasks and says what each found as `proptastic run` does, `-Pproptastic.only`,
  `-Pproptastic.at` and the run's other options taken as properties, and a failure's rerun line is
  `./gradlew proptasticRun -Pproptastic.only='…' -Pproptastic.seed=0x…` (decision 102).
- **The Gradle plugin fuzzes.** `./gradlew proptasticFuzz -Pproptastic.for=20s` searches the
  properties as `proptastic fuzz` does and prints what it prints: on a test JDK of 24 or later, the
  plugin's own fuzz worker runs on the test task's class path and JDK with the agent,
  coverage-guided; below it, the test task runs the properties in a round with a fresh seed, and
  the first line says why the search isn't coverage-guided. `.proptastic/fuzz/` is the task's
  output (decision 102).
- **`proptasticRun` registers a property added since the last run.** A test class that calls
  `forAll` and changed since the manifest was written runs whole beside the properties chosen,
  under its source set's test task, so a new property is run and registered as `proptastic run`
  registers it, not only on a run with no manifest.
- **A cancelled Gradle build says what the plugin stopped.** When `proptasticRun` or a round of
  `proptasticFuzz` is cancelled, the plugin says what `proptastic` says when stopped,
  `proptastic: stopped with Ctrl-C, … To run it again:` and the task's own command, or what the
  round searched, and the build fails as Gradle fails a cancelled build (decision 102). It's said
  wherever the build's output still goes after the cancel, an IDE's run or the daemon's log: the
  `gradle` client a terminal runs exits on Ctrl-C without waiting for it.
- **The Gradle plugin explains a property.** `./gradlew proptasticExplain` prints what
  `proptastic explain` prints from the last run: with `-Pproptastic.property=sorts`, the card, how
  sure a pass is in full, a model's outcomes (`-Pproptastic.outcome=leap`), the counterexample
  saved, the corpus and the proposals, each command it offers written as the build's own. A
  property with no last run runs once first, through its test task; bare, it lists every property
  (decision 102).
- **The Gradle plugin keeps a counterexample.** `./gradlew proptasticExample` does what
  `proptastic example` does and prints what it prints: bare, what's waiting;
  `-Pproptastic.id=c890c8808` pins it in the property's chain before the build compiles the tests,
  then the test task replays the property's examples alone and says whether it still fails;
  `-Pproptastic.propose`, `-Pproptastic.accept`, `-Pproptastic.remove` and `-Pproptastic.prune` as
  the CLI's. A pinned line that doesn't compile fails the build, and is taken out again, said after
  the build's own failure (decision 102).
- **The Gradle plugin keeps the corpus.** `./gradlew proptasticCorpus` shows, merges and prunes
  `.proptastic/corpus/` as `proptastic corpus` does, and prints what it prints:
  `-Pproptastic.merge=ci-corpus` copies CI's in, `-Pproptastic.prune` drops orphans, the stale
  entries that no longer decode, those a minimal cover doesn't need and those past 16 a property.
  A prune of stale entries runs their properties first, through their test task, so the library
  re-keys those that still decode (decision 102).
- **A Maven plugin.** `io.proptastic:proptastic-maven-plugin`, goal prefix `proptastic`, runs the
  CLI's five commands from a Maven build with no native CLI: `./mvnw proptastic:run`, `fuzz`,
  `explain`, `example` and `corpus`, each option a `-Dproptastic.<name>` user property, each
  command it prints written as `./mvnw` (with `-pl` in a module) takes it. As a build extension
  (`<extensions>true</extensions>`) it sets the settings in its `<configuration>` on Surefire and
  Failsafe, and puts the phase a goal needs before it, so `proptastic:run` compiles and runs the
  tests it answers of (decision 102).
- **Docs: Build plugins.** A guide to the Gradle and Maven plugins, with output captured from real
  runs: adding each, their options and settings, the five commands, and where they differ from the
  command line. Install and Running in CI lead with the plugins for a Java project.
- **The Gradle plugin builds the models a test follows.** `proptasticTlc` model-checks each TLA+
  spec in `models/tla` with TLC and writes the state graph a stateful test follows beside it;
  `proptasticTlcCheck`, run by `check`, fails until that graph is current; `proptasticLakeBuild`
  runs `lake build` in `models/lean` before the tests, or says how to install Lean. TLC is fetched
  at a pinned version and checksum, and set as `PROPTASTIC_TLC` on the tests (decision 103).
- **The Maven plugin builds the models a test follows.** `proptastic:tlc` writes each TLA+ spec's
  state graph beside it, `proptastic:tlc-check` fails at `verify` until it's current, and
  `proptastic:lake-build` runs `lake build` before the tests, or says how to install Lean. As a build
  extension, the plugin adds them where a module has models, and sets `PROPTASTIC_TLC` on Surefire
  and Failsafe to the TLC it fetches (decision 103).
- **On Maven Central.** `io.proptastic:proptastic` and its modules, `proptastic-kotlin`,
  `proptastic-agent`, `proptastic-fuzz`, `proptastic-internet`, `proptastic-commands` and the
  build plugins, `proptastic-gradle-plugin` and `proptastic-maven-plugin`, each with its sources
  and javadoc, signed; and the Gradle plugin, `id("io.proptastic")`, on the Gradle Plugin Portal.
- **A model written in Java takes a few lines.** `Model.serve(name, outcomes, values -> answer(…))`,
  called from the model's `main`, speaks the model protocol: its first line, each try's values read
  as JSON, and each answer written, a function that throws said as the model's error. A test
  follows it with `java(TheModel.class)`, with no `java -cp …` to write (decision 104).
- **A Lean model starts from a template.** `Proptastic.serve`, a small Lean library, speaks the
  model protocol, so a Lean model's `main` is one line, not about seventy. The docs serve a Lake
  project to start from at `/lean-model/`: a counter model, a theorem about it, and the protocol,
  the same files the build checks with `lake build` (decision 104).
- **Values a step makes, for later steps to use.** A stateful test's step can keep what it made,
  such as the number of an account it opened, and a later step can draw one of the values kept so
  far: `var accounts = handles("account")`, `.step("open", bank -> accounts.keep(bank.open()))`,
  then `accounts` in a domain's place, `.step("deposit", accounts, amounts(), Bank::deposit)`.
  `accounts.drop(account)` says a step is done with one. A failure names each by the order it was
  kept, `var account1 = open()` then `deposit(account1, 1)`, and pins it as
  `step("deposit", handle("account", 1), 1L)`. Shrinking that deletes the step that made a value
  makes the steps that used it use another, or skips them. Steps that draw no handles draw as
  before, so their seeds reproduce the same runs.
- **Getting started has a page on following a model.** "Follow a model" checks a batching counter
  against the one line it should do, `i = i + 1`, after every step; proptastic shrinks the bug to
  four increments where `get()` says 0 and the model 4, and the fix is two lines swapped. The
  Quickstart, the Overview, Stateful testing and Compare with a reference point to it, and the
  "Designs and models" guides are no longer collapsed.
- **A step's argument from the state.** `fromState(state -> domain)` in a domain's place draws a
  step's argument from a domain the state gives as the run reaches the step:
  `.step("withdraw", fromState(purse -> longs().atLeast(1).atMost(purse.balance())), …)` draws
  only amounts the purse holds, where `assume(amount <= purse.balance())` threw most tries away.
  The step's precondition is checked before its arguments are drawn, so the domain can rely on it.
- **The counter, in TLA+ and in Lean.** Two guides follow the quickstart's batching counter again:
  against a TLA+ spec of a few lines, where the failure names the step the spec doesn't allow, with
  the bound and `-deadlock` explained; and against a Lean model with a proved theorem, where a pass
  says what it proved. Each builds its model with the plugins' tasks.
- **Steps before the threads.** Each try of `.threads(n)` now takes some steps on one thread
  first, then the threads' steps: an account opened and paid into before two withdrawals race. A
  step's part is drawn before it, so shrinking moves a step that needn't overlap from its thread
  to before the threads, and a failure shows the fewest steps on threads under `first`. Its pin
  starts with `first(…)`: `.example(first(step("deposit", 100L)), thread(…), thread(…))`. Steps
  that draw handles or `fromState` now run on threads, drawn on the state the first steps leave.
- **A spec too big for a graph is followed by TLC traces.** A graph is worth committing up to about
  10,000 states, so past that the build plugins (and the build's `tlc` tasks) stop TLC, write no
  `.dot`, and say why. With no graph beside the spec, `spec(…)` follows it by TLC traces: once the
  runs are done, each distinct step they took goes to TLC in one job for the property, at the
  constants the config sets, however large. A step TLC doesn't allow fails as the graph's does,
  `allowed`, `did` and `differs` from one more TLC run, and shrinks, each step TLC judged kept so a
  shrink sends only new ones. The pass names the way: `(TLC traces: 673 steps, 16 distinct)`.
  It needs `PROPTASTIC_TLC`; without it the pass says the steps weren't checked. The state must
  give every variable the spec declares, and a value past TLC's 32-bit integers leaves the model.
- **`@Internal` marks what isn't the API.** Some types are public only so proptastic's own code can
  reach them: `Points`, `Probes`, `Compares` and `Fuzzing`, which rewritten code and fuzz's worker
  call, the constructor a step builder's generated class calls, and `io.proptastic.core` but for
  `PropertyFailure`, `Step`, `FirstSteps`, `ThreadSteps` and `Handle`, which a test holds. They're
  marked `io.proptastic.Internal`, may change in any release, and the API reference leaves them
  out. Everything else public in `io.proptastic`, `io.proptastic.bounds` and
  `io.proptastic.serials` is the API.
- **Docs: Compatibility.** A page that says what each release keeps from the one before, from
  1.0.0: the API less what's `@Internal`, pins, counterexample ids, the files and their schemas,
  the command line, settings and the failure format mutastic reads are kept until a major; what a
  seed draws, defaults and wording may change in a minor, with notes; a patch fixes bugs and never
  changes what a seed draws.
- **Test-first pages.** "Test first with properties", under Concepts, says how red, green and
  refactor go with a property written first: the shrunk counterexample is the next thing to
  build, and a pin keeps it checked; and when an example is the better first step. Three guides
  work it: paging a list a cycle at a time, every failure as the build prints it; the same loop
  with a coding agent in the agent format; and refactoring under properties, with the old code or a
  model as the reference and mutastic to check the properties are strong enough.
- **A cheatsheet.** One page of the docs, to keep open or to print and pin up: writing a
  property, the common domains and how to combine them, dates, decimals, identifiers and text by
  pattern, assumptions, pins and seeds, a failure read line by line, steps and threads, the
  command line, coding agents and the main settings. Its Download PDF button gives it ready to
  print on A4 or US Letter, printed from the page each time the site is built.

### Changes

- **Shrinking keeps the bug it found.** A smaller input is kept only when it fails the same way:
  the same exception type, and the same place in the test or a message of the same shape. A
  property with two bugs used to slide from one to the other, so its report could show an input
  for a failure that never happened: a round trip that returned the wrong value was reported as
  the `NumberFormatException` a simpler input throws.
- **Strings lean to the characters that break text handling.** About one character in four drawn
  at random is an edge character: `\`, `|`, quotes and other separators, whitespace beyond the
  space, the ends of ASCII and Latin-1, characters past the Basic Multilingual Plane, combining
  marks and joiners, and bidi controls. A string of up to 8 characters now holds a `|` or `\`
  4.9% of the time, not 1.1%, and a combining mark 9.0%, not 0.3%. A character is still one
  choice in the same order, so shrinking still lowers it toward plain ASCII, and saved
  counterexamples and corpus entries decode as before; but a seed now draws other strings than it
  did, so a rerun line printed before this release draws other inputs.
- **A wide counterexample breaks over lines, and its pin line still compiles.** In the stacked
  form, a value too wide for its line breaks as google-java-format breaks a call: nested records,
  lists, maps and optionals an item a line, four spaces further in, and each draw on a line of its
  own. The pin line breaks the same way. A nested record or enum is now named from its top-level
  class, `new Orders.Line("", 0, Orders.Status.OPEN)` where it printed `new Line("", 0,
  Status.OPEN)`, which compiled only inside `Orders`; one nested in the test's own class keeps its
  short name.
- **Shrinking reaches the least failing value where it used to stop short.** A failure that comes
  and goes along the number line (a round trip that drops a leading zero fails on 1 to 9 cents in
  every hundred) shrank to whatever a binary search last landed on, `cents = 167301` or `101` from
  some seeds, though `1` fails too: a value is now halved again while its half still fails. And a
  map's entry, its flag, key and value three choices, can be deleted from the middle, so a map
  shrinks to the entries that fail, not keep ones that play no part.
- **A property is named for its test in Spock, Kotest and a plain `main`.** Spock's report called
  every property `fromCache`, the Groovy runtime's frame, and saved each feature's failure under the
  same id, so one feature's replayed in the next; Kotest's called it `invokeSuspend`; and both
  printed a rerun line that found no tests. A Spock feature is now named as its spec names it
  (`sort keeps the size`) and rerun by that name. A Kotest test, whose name isn't on the stack, is
  named by its spec's file and line (`SortSpec.kt:11`) and rerun with its spec. A property in a
  plain `main` is named with its line, `main (SortCheck.java:13)`, so two in one method have ids of
  their own.
- **Maven's summary line names the test, not its lambda.** Surefire builds a failure's summary from
  the frames in the test's class, so it read `SortTest.sortKeepsSize:18->lambda$sortKeepsSize$e36ab020$1:18`.
  A failure's stack now reads the check's body as the test method at the assertion's line, without
  proptastic's frames between them: `SortTest.sortKeepsSize:18 expected: <2> but was: <1>`. That
  holds for a body over several lines, for Kotlin's lambdas, and for a Spock feature's closure
  (`SortSpec.sort keeps the size:11`).
- **The counterexample line shows numbers as they're written.** It printed them in Java's source
  form, `aliceHas = 50L, bobHas = 0L`, which is for pasting, not reading. Now it's `aliceHas = 50,
  bobHas = 0`, and `-2147483648` and `NaN` for `Integer.MIN_VALUE` and `Double.NaN`; the `pin it:`
  line keeps the source form, so it still compiles where it's pasted.
- **The `rerun:` line runs the task that ran the test.** It always said `./gradlew test`, so a
  property under another task (the docs' `docsTest`, an `integrationTest`) printed a line that ran
  nothing; under Maven's Failsafe it said `test -Dtest=…`, which Failsafe doesn't run. It now names
  the Gradle task a test worker runs for, and under Failsafe says `verify -Dit.test=…`.
- **A pin line names its values.** With several draws, `.example(50L, 0L, 50L)` left a reader to
  count positions against the counterexample line. Each value now follows a comment naming its
  draw, `.example(/* aliceHas */ 50L, /* bobHas */ 0L, /* amount */ 50L)`, which still compiles
  where it's pasted, in Java and in Kotlin. One draw, or a check whose parameter names javac didn't
  keep, pins as before.
- **A Spock feature's inputs are named.** A Groovy closure reaches proptastic as a proxy around it,
  not as a lambda, so its parameter names weren't found and the counterexample read `[0, 0]`. They
  come from the closure's `doCall` now, which groovyc compiles with the same debug information
  javac does: `shrunk counterexample: xs = [0, 0]`.
- **`booleans()`, `elements(…)`, `oneOf(…)` and an enum's `any(…)` draw each value as often as the
  others.** `booleans()` drew `true` 53% of the time; a choice among a few values drew the last a
  little more, and among many the first four about 14% each of ten, so repeating a value was only a
  rough weight (`BUY, BUY, BUY, SELL` drew `BUY` 70%). Each is now even, and repeating a value is
  an exact weight: three in four. The first value is still the simplest, which a counterexample
  shrinks to. Seeded runs draw other values than they did.
- **A whole number's range is drawn at both ends.** Only the end farther from 0 was leaned to, so
  `integers()` drew `Integer.MIN_VALUE` one try in 16 but almost never `Integer.MAX_VALUE`, and
  `integers().atLeast(-100).atMost(100)` drew 100 less than once in 100. The near end is now drawn
  as often as the far end, one try in 16. Seeded runs draw other values than they did.
- **`doubles()` draws any number in its range, both its ends, and a range like [0, 1) less often
  as `0.0`.** The "any number" third of a try's draws lay within a hair of the lower bound about a
  fifth of the time (`doubles().atLeast(-1e9).lessThan(1e9)` drew −999,999,999.99… 20%), and its
  upper end was never drawn exactly. It is now drawn evenly, each end exactly one time in 16. A
  range holding one whole number spent a third of its tries on it: `atLeast(0).lessThan(1)` drew
  `0.0` 38% of the time, and now about 6%. Seeded runs draw other values than they did.
- **`weighted(n, domain)` weighs a part of a `oneOf(…)`.** `oneOf(weighted(3, elements(BUY)),
  elements(SELL))` draws `BUY` three times in four: each part in proportion to its weight, one
  without a weight weighing 1. A failure still shrinks to the first part.
- **`.edges(…)` gives a domain edge values of your own.** `integers().atLeast(1).atMost(3000)
  .edges(1600, 1900, 2000)` draws one of them one try in 8, on top of the domain's own, so a bug at a
  value too rare to be drawn, such as a leap-year rule that forgets every 400th year, is found.
- **`strings().from(…)` draws strings from an alphabet.** `strings().from("ACGT")` draws only those
  characters, each as often as another, the first the simplest, so a counterexample shrinks to
  `"A"`. It bounds as any string does: `.ofLength(atLeast(1), atMost(12))`, before or after.
- **`.averageSize(n)` and `.averageLength(n)` set how long a collection or string is on average.**
  A collection or string was always its minimum and about 7 more. `lists(…).averageSize(20)` draws
  20 elements on average, within its bounds; the size still varies, and the shortest is still the
  simplest.
- **`doubles()` draws `NaN` and the infinities.** Unbounded, one try in 16 is `NaN`, `Infinity` or
  `-Infinity`, where comparisons, `Math.max`, sorting and `equals` go wrong; a failure `0.0` also
  causes shrinks to it. `.finite()` leaves them out, and so does any bound. Seeded runs
  of an unbounded `doubles()` draw other values than they did.
- **`any(…)` draws sealed interfaces and classes.** A sealed type is a `oneOf(…)` of the subtypes it
  permits, in order, the first the simplest, so `any(Order.class)` draws market and limit orders. A
  type that holds itself, such as `record Add(Expr left, Expr right) implements Expr` or a tree with
  a `List` of children, is drawn too, and every draw ends; a record that holds itself with no way to
  stop is refused with what to change.
- **`any(…).with(Record::component, domain)` gives a component its own domain.**
  `any(Trade.class).with(Trade::quantity, integers().atLeast(1))` draws every other component by
  its type and the quantity from the domain given, wherever a `Trade` is drawn, however deep. The
  component is named by its accessor, so it compiles and refactors; one the type never holds is
  refused.
- **`any(…)` draws Kotlin's data classes, objects and sealed classes.** A `data class` is drawn
  through its primary constructor, component by component, as a record is; an `object` is its one
  instance; a `sealed class` or `sealed interface` is a `oneOf(…)` of its subtypes, as a Java sealed
  type is. They're read by the shape Kotlin compiles them to, so proptastic needs no Kotlin library.
  `.with(…)` overrides still name a record's components only.
- **The docs are grouped by what you came to do.** A "How it works" group holds How values are
  drawn, and Seeds and replay and Shrinking, now pages of their own. A "Guides" group holds A bank
  account. The papers page is "Further reading", at `/further-reading/`, last in the sidebar, so
  it isn't confused with a reference section.
- **A blank system property counts as not set, for every setting.** It already did for the seed,
  the profile and the log. Now a blank `-Dproptastic.statistics=` or `-Dproptastic.agent=` leaves
  the choice to the environment variable instead of turning it off, and a blank
  `-Dproptastic.dir=` means the default directory instead of the current one.
- **A model's difference reads "code said".** Following a model, a difference printed `model
  Desk.canExecute said true, code did false`; it now reads `code said false`, as the model and the
  code each give an answer.
- **"Follow a model" reworked.** The page opens with the desk's problem, defines a model, TLA+, TLC,
  Lean and Lake before it uses them, and shows every pass and failure as the build prints it. The
  model is one class, `DeskModel`, with `process()` to start it. A new section says why a spec
  needs a `last` history variable, and what it costs.
- **A counterexample names its records' components.** `order = new Order(0, 1, 1)` left the reader
  to count which number was which. A counterexample holding a record now ends with a comment naming
  each record type's components, `order = new Order(0, 1, 1)  // Order(held, quantity, limit)`, so
  the line still pastes as Java. Stacked, the comment is a line of its own under the value. A value
  holding no record has none.
- **Docs code fits the page.** Every code block on the docs site now fits 80 columns, the width a
  page's code column shows without scrolling, and the build fails on one that doesn't. Long lines
  of a run's output wrap instead of scrolling.
- **TLA+ in the docs is highlighted, and traces are drawn.** The guides' TLA+ specs and TLC configs
  are highlighted with vscode-tlaplus's grammars, and each counterexample TLC finds in "From design
  to code" is drawn as a timeline of the two orders and the desk, from the trace the build captured.
- **"From design to code" rebuilt around each design.** Every design has the same beats: the idea in
  a sentence, its TLA+ with a reading in plain words, a prediction to make, TLC's verdict and a
  timeline of the run it found. A table of verdicts leads the page, each design is a module of its
  own, the Lean proofs are shorter, with one shown step by step, and `last` is gone from the design:
  proptastic adds it when the test follows the spec.
- **Following a model says which version, and how sure a pass is.** A failure leads with the
  verdict, `does not follow model Trading.reserve 0.1.0 (Lean)` or `does not follow spec Reserve
  sha256:a125e337 (TLA+)`, and a pass names the same version. The version is the model's own (a
  Lake package's `version`, a spec's `\* version:` comment, or `"version"` in the protocol's first
  line), else a hash of its sources. A pass adds `how sure: 0 of 100 tries failed, so under 3% of
  inputs drawn this way fail it (95% confidence)`: the rule-of-three bound over the random tries,
  about what was drawn, not the inputs code meets in use.
- **Settings are named by their environment variables.** Every setting is a `PROPTASTIC_`
  variable, the same name in every edition: `PROPTASTIC_SEED`, `PROPTASTIC_TRIES`,
  `PROPTASTIC_EVENTS`, `PROPTASTIC_COLOR` and the rest. The Settings page heads each with its
  variable, the docs name them so, and the contract lists them. Java still reads each as a system
  property, the variable in lower case with dots for underscores (`proptastic.tries`), which wins
  over the variable as before; nothing you set stops working.
- **The guides' stateful tests generate their steps.** The trading desk's test in "Follow a model",
  "From design to code" and "From code to design" takes its steps from `Reserve`, an interface of
  the spec's actions marked `@StepBuilder`, so its steps are named for the actions by the compiler
  and its pins are typed: `.example(ReserveStep.reserve("A"), ReserveStep.reserve("B"))`. The
  inherited desk's steps stay hand-written, since they call desk methods of other names, and
  "Stateful testing" now says when to pick which.
- **A pin by name says where typed pins come from.** A stateful failure whose steps are written by
  hand pins them by name, `step("withdraw", 60L)`, which compiles whatever name it says. Its pin now
  ends with a dim note, `// typed pins come from @StepBuilder`, under it when stacked, so a reader
  learns that generated steps pin as calls the compiler checks. Steps a step builder generated, and
  record steps, pin as before, with no note.
- **A model's JSON tags variants, compares sets as sets and keeps big numbers exact.** A sealed
  interface's record is sent as `{"Deposit": {"amount": 5}}`, or `"Close"` for one without
  components, as Lean's derived `ToJson` and Rust's serde write it, where before two variants with
  the same components sent the same JSON. An answer that's a set matches the model's array in any
  order. A `BigInteger` is a whole number at any size, sent with every digit and read back exactly,
  where before it became a double and a model's number past 64 bits failed to parse.
- **A string shrinks to everyday characters first.** A property on Java's `length()` shrank
  `length() > 5` to `"aa𐀀𐀀"`, four characters that Java counts as six, as it took fewer choices
  than `"aaaaaa"`. A counterexample with fewer characters past printable ASCII is now the simpler,
  so it shrinks to `"aaaaaa"`, and a list of strings to `["aaaa"]` (decision 43).
- **Tries 0 replays what's kept.** `PROPTASTIC_TRIES=0` runs the pinned examples, the saved
  failure and every corpus entry, and draws nothing new, as the CLI's `run --replay` asks
  (decision 53). In the `local` and `nightly` profiles, where corpus entries count among the tries,
  tries 0 ran none of them.
- **A thread paused at a lock says so: `paused before it takes "account"`.** On threads, a
  preemption now names where the paused thread stopped, so the steps read as the schedule ran them.
- **Every count has its thousands separated.** A model's outcome that never came up said `1000
  tries`, and outcome and action counts printed `2273`, while claims and how-sure lines printed
  `1,000`. Every count of tries, runs, schedules, values or the like is now written `1,000`;
  positions, thread and step numbers, seeds, percentages, formulas and source code stay plain
  (decision 72).
- **A step's own code switches at most 100 times.** With the agent, a step that loops over a field
  made a switch point at every read, so one loop could widen the search past what it could finish.
  Past 100 points in one step, the rest of it runs without switching, and the pass says so with a
  `!` line (decision 74).
- **The docs' pages are in folders that won't move.** Before any URL is published, the pages are
  under `getting-started/`, `concepts/` and `guides/`, as mutastic's are; the `why:` line under
  `how sure:` points to `concepts/how-sure-is-a-pass`. The site also serves `llms.txt` for coding
  agents.
- **Leap days come up twice as often.** The calendar edge around 29 February was every year's 28
  February, 29 February and 1 March, so most of its draws were ordinary days. It's now a leap
  year's three days and a non-leap century year's 28 February and 1 March, the years a leap-year
  rule gets wrong: `dates()` draws 29 February one try in a hundred, where it drew it one in two
  hundred, so a run of 100 tries usually meets one (decision 80).
- **The docs show failures and passes in colour.** Every failure and pass a page shows is in the
  colours your terminal shows it in, as the frameworks page already was, from a run with
  `PROPTASTIC_COLOR=always` that the docs build holds to the page's plain text. Output proptastic
  prints plain, such as an agent's format or a Gradle report, stays plain.
- **A share too rare also offers an example.** Under `covered too little`, the `!` line goes on:
  `or check one input you know every run: .example(…), in place of require`. An example runs every
  time; a seed would pin one run's draws, and stop reaching the case once any domain changed, so
  the line never offers one.
- **A counterexample's file name is safe everywhere and no other test's.** It was the test's name
  with anything unusual made `_`, so `a b` and `a_b` shared a file, as did `Foo` and `foo` on a Mac
  or Windows, and a test could replay another's counterexample; a name starting `CON.` was refused
  on Windows, and one starting with a dot was hidden. A name is now at most 80 safe characters of
  the test's name, never hidden or a Windows device, then `-` and a hash of the name exactly:
  `bank.BankAccountTest_aTransferWithAFeeKeepsTheTotal__-64373114.txt`.
- **Domains and choices shows the choices behind a value.** A failing list of digits, `[3, 7]`, with
  the choices its run saved, read one by one, and what shrinking does with them.
- **Targeted tries, rewritten.** The page starts from the bug a score can find, shows the climb in
  a real run's counts, says how the climb works on choices, and when a score helps and when a
  better domain does.
- **The domains guide shows `assume(…)`.** A new section, "Skip a try with assume", with a property
  that uses it, when to build a domain or a filter instead, what happens when it rejects too much,
  and JUnit's `assumeTrue(…)`, which skips a try the same way.
- **A test's event and its corpus are named as its counterexample is.** An event's file, a
  corpus's folder and the folder of a search's kept inputs were the test's name with anything
  unusual made `_`, so `a b` and `a_b` shared one, as did `Foo` and `foo` on a Mac or Windows: a
  test could read another's event or run another's corpus. Each is now named by the counterexample
  file's rule, safe everywhere and no other test's:
  `events/bank.BankAccountTest_aTransferWithAFeeKeepsTheTotal__-64373114.json`.
- **The docs have an address, `https://docs.proptastic.io/`.** The `how sure:` line's `why:` points
  at the guide there, `https://docs.proptastic.io/concepts/how-sure-is-a-pass/`, not at the page's
  source on GitHub, and the site's sitemap and canonical links say it.
- **A seed draws different values than in earlier builds.** A `rerun:` line an earlier build
  printed no longer draws the inputs it drew then. Saved counterexamples, corpus entries and pins
  still replay, as they replay by their choices, not by the seed. Seeds a few apart now draw
  unrelated values, where seeds 1, 2 and 3 drew nearly the same ones a few tries apart.
- **A byte string shows in hex: `HexFormat.of().parseHex("cafebabe0000")`.** The counterexample
  line and the pin line showed a `byte[]` signed and in decimal, `[-54, -2]` and
  `new byte[] {-54, -2}`; both now show its bytes in hex, in a form that compiles where it's
  pasted (decision 93).
- **Coverage-guided fuzzing follows one header reader through twenty searches.** The concept page
  now starts from why random tries miss code behind a narrow check, and follows a reader whose bug
  only `CA FE BA BE 00` reaches through ten random searches of a million tries and ten guided
  ones, drawn as they climbed, with the inputs a search kept, how it changes them, the values the
  code compared with, what a search claims, when a better domain beats it, and where it can't go.
  Every count on it is from searches the build runs again; `proptastic fuzz`'s own outputs are
  from the same reader.
- **`require` is sure to one in a billion, and says when it can't tell.** A label failed when it
  was below what was asked at about 1 in 2,000, and passed silently if still unsure after 16 times
  the tries. It now fails only when its share is surely below nine tenths of what was asked, passes
  only when surely at or above it, and draws more tries in between, up to 64 times as many. A label
  still unsure there is incomplete: the pass says which, and how sure it got, as do its event and
  `proptastic run`'s summary, agent notes and `run-finished`. `PROPTASTIC_CERTAINTY` sets how sure,
  `1e-9` by default, and `PROPTASTIC_INCOMPLETE=fail` fails the property on an incomplete label,
  for CI. A property with `require` may make more tries than it did.
- **Shrinking works on whole elements, records and steps.** Each draw now records where it starts
  and ends in the choice sequence, nested as the draws were, and the shrinker uses those spans: it
  deletes or zeroes a whole value longer than 8 choices, and merges a step into another of its kind
  however many choices sit between the step's flag and its amount. A record step's deposits of 60
  and 40 used to stay apart because the pick of a sealed type's subtype sat between them; the
  bank guide's failure now shrinks to three steps, not four. Spans are worked out again on every
  replay, so no saved counterexample, id or corpus entry changes (decision 108).
- **Seeds draw other runs on threads.** As each step on threads now has its part drawn before it,
  the first steps or a thread, a seed printed by an earlier `rerun:` line of `.threads(n)` draws a
  different run. Pins replay as before.
- **Typed pins read as the steps do, handles included.** A failure of generated steps pins them as
  the calls they are, `.example(open(), deposit(account(1), 1L), transfer(account(1), account(1),
  1L))`, line for line as `shrunk steps:` reads them (`var account1 = open()`, `deposit(account1,
  1)`), with a dim note naming the import the pin needs, `// import static bank.BranchingStep.*`.
  Mark a step builder's handles with `@Handle("account")`: on a method, its step keeps what the
  method returns; on a parameter, the step draws one the run kept, so its generated method takes no
  domain for it. The generated `BranchingStep.account(1)` names a handle in a pin, typed or by name,
  `step("close", account(1))`. Breaking: a generated pin was `BankingStep.deposit("alice", 1L)`,
  and a generated step that drew a handle pinned by name; the old qualified call still compiles and
  replays. "Stateful testing" shows handles from an interface.
- **Docs: the pages say what 1.0 does.** Failure output shows handles, first steps, the TLC
  traces pass and an incomplete pass; the glossary has handles, first steps and TLC traces;
  shrinking says it drops whole elements and steps and moves steps before the threads; the pages
  on specs point to TLC traces where a graph runs out; `PROPTASTIC_TLC` says what traces need it
  for; and Follow a model's first page reads more plainly.
- **A race's failure says what every thread saw, and every order tried.** When no order of the
  threads' steps, one at a time, gives what they saw, the failure now lists each thread's answers
  under `they saw:`, each order tried one at a time and where it stopped fitting under
  `one at a time:` (the four that got furthest, and how many more, when there are more), and which
  step began before another and ended after it: `thread 1's withdraw(1) → true began before
  thread 2's withdraw(100) and ended after it`. It showed only the closest order and one thread's
  answer. In the interleaving, a lock taken and let go with nothing between is one line,
  `locks and unlocks "account"`, and where a schedule has one lock, a column names it the first
  time only.

### Fixes

- **An AssertJ failure no longer starts with a blank line.** AssertJ's messages begin with a line
  break, so a property asserting with AssertJ printed an empty first line above the assertion. The
  blank lines before a message are now left out; the message keeps its own layout, such as the
  `expected:` and ` but was:` lines.
- **A failure under a filter shrinks past the values the filter rejects.** A binary search read
  each rejected value as a pass, so `integers().filter(n -> n % 2 == 0)` failing over 100 shrank to
  `150`, though `102` fails too. Once the other ways of shrinking are stuck, the few values just
  below each choice are tried, and it reaches `102` from every seed. A filter that keeps one value
  in ten or fewer can still stop a little short; `.map(…)` shrinks exactly.
- **A sum of bounded items shrinks to the fewest full ones.** A basket of items up to 1,000 cents
  that failed at 5,000 or more shrank to whatever the last deletion left, `[384, 835, 883, 905, 993,
  1000]`, as dropping or lowering any one item alone took the sum below. Shrinking now spreads an
  item over the room the others have and deletes it, so it reaches `[1000, 1000, 1000, 1000, 1000]`
  from every seed.
- **Two stale lines in the docs.** A bank account said a `long` counterexample prints `50L`, where
  it prints `50` and only the pin is Java source; Shrinking's description said "a failing input"
  where it means a counterexample.
- **The last counts without thousands separators.** The `large` health check's counts, the
  `filter` check's tries and a threaded pass's threads print `1,000`, as every other count does
  (decision 72).
- **A domain that goes on growing no longer runs a pass out of memory.** After a random pass,
  proptastic counts the domain's values to say whether `.exhaustively()` could check them all; for
  a set, whose repeated elements leave it the same size, or an unbounded list, each value counted
  took two more choices than the last, so a pass of 8,000 tries of `sets(integers())` ran out of
  memory. Counting now stops at a draw of more than 1,000 choices, as no such domain is small, and
  `.exhaustively()` refuses one at once.
- **A model's outcome or a spec's action that never came up names its seed.** The failure said
  how many tries it counted, but not the seed they were drawn from, so a run with no seed set that
  failed this way couldn't be run again. It now says `(seed 0x…)` after the count, and ends with
  the `rerun` line, as every other failure does (decision 77).
- **A sealed type's subtypes are drawn in the order its `permits` names them.** `any(…)` took
  them in the order `Class.getPermittedSubclasses()` gave, which Java doesn't promise, and the
  first is the simplest, so draws and shrinks rested on it. The order is now read from the class
  file, as javac wrote the `permits` clause, and a permitted subtype that can't be loaded is an
  error naming it, where it was left out unsaid (decision 84).
- **Serials and UUIDs shrink to their anchor, whatever the seed.** About one failure in thirty
  from `inSerials(…)` shrank to an edge, Excel 1904's 0.0 or Excel 1900's 60.0, and about one in
  four from `uuids()` to the nil UUID, as an edge took fewer choices than the anchor. Each now
  draws its value first and its edge after, so an edge's choices are never fewer. What a seed
  draws from `inSerials(…)` and `uuids()` changes, so a printed rerun line from before may
  draw another value.
- **A stateful test shrinks to the fewest steps.** A counter that breaks at 15 stopped at
  `add(2), add(3), add(10)`: the gathering pass, which empties one item into the others, skipped
  a step whose kind, a choice of one, sat between its flag and its arguments. It now steps over
  such choices, and the same run shrinks to two steps.
- **An invariant a step breaks on threads is its own bug.** Two increments on one thread, the
  first breaking an invariant the second hid from the end state, failed as "no order of the
  threads' steps…", and shrinking kept that, as taking the second step away made it an invariant
  failure. A run where every order breaks an invariant is now keyed by that invariant, so it
  shrinks to the one step and says `invariant "…" broke after the threads' steps`.
- **A counterexample found at an edge shrinks to the smallest value that fails.** A failure found at
  an edge shrank only among the edges of its kind: `durations()` stopped at 23 hours where 2 hours
  and a second failed, a date at a month end, and `.edges(1600, …)` at 1600 where 400 failed. Now
  it shrinks among the edges first, then leaves them for the smallest value that fails, an edge or
  not, for every domain with edges. A failure only an edge causes, such as a leap day, still
  shrinks to the edge nearest the simplest value, 29 February 2000, now also when the leap day was
  drawn plainly rather than as an edge.
- **A sum of items drawn from 1 shrinks to the fewest.** Withdrawals of 1 to 100 that overdraw an
  account of 100 stopped at three, `[2, 33, 66]`, from some seeds: gathering one item into another
  moved its choice, one less than its value, so the sum fell one short and passed. An item is now
  also gathered as one more than its choice, and the same run shrinks to two withdrawals.
- **Counts read the same on every machine.** Some counts and shares were written in the JVM's
  default locale, so a German machine printed `failed after 1.501 tries` and `42,0%`, and a Swiss
  one `1’501`. Every number proptastic writes now uses English commas and a point, whatever the
  locale (decision 72).
- **Escapes are the same on every JDK.** Which characters a value, a pin line or an event escapes
  followed the JDK's own Unicode data, so a character Unicode assigned after Java 17's 13.0
  printed as an escape on 17 and as itself on 25. proptastic now follows Unicode 16.0.0, as the
  contract pins it, on every JDK. It also escapes the C1 controls (U+0080 to U+009F), and an event
  escapes the same characters a value does (decision 101).
- **Shrinking goes all the way once the JIT throws without a trace.** After HotSpot compiled a line
  that threw a null pointer, an index out of bounds or another of its own exceptions often, it
  threw one made in advance, with no message or stack, which shrinking took for another bug: the
  counterexample came out half-shrunk, and different from run to run. Such a failure is now the
  same bug as any of its type, so no `-XX:-OmitStackTraceInFastThrow` is needed.
- **A fuzz search uses a negative value the code compares with.** Java compares a byte signed, so
  `bytes[0] != (byte) 0xCA` compares with -54, which a search's compared values never put into an
  input: no byte's choice holds -54 as it is. A negative value now goes into a choice a byte, short,
  int or long wide as the bits it has there, -54 as `CA`. Five guided searches of a reader that
  checks its magic bytes this way found its bug in none of 50,000 tries each; now all five do, in
  2,346 to 8,080 tries.
- **A targeted try's or a fuzz search's change to anywhere lands anywhere.** One change in eight
  is meant to put a choice anywhere in its range, but it drew a 63-bit number and clamped it to the
  choice's bound, so it put the choice at its bound every time. It now draws evenly in the range.
- **The agent switches at VarHandles, and says what it can't switch inside.** A lost update
  written through a `VarHandle` (`getVolatile`, then `setVolatile`) had no switch point, so
  `.threads(n)` passed it and claimed the bound searched. The agent now puts a point before each
  VarHandle access and fence, and before each `java.util.concurrent.locks` call it doesn't
  schedule itself, such as a `StampedLock`'s or `LockSupport`'s. Where the rewritten code defines
  a hidden class, makes a field handle or reaches a field by reflection, the next pass says so
  once, with a `!` line, as a race there can be missed (decision 65).
- **The agent switches at array elements.** A lost update on an element of a final array,
  `counts[0]++` on a `final int[]`, had no switch point, as the field holding the array is never
  written, so `.threads(n)` passed it and claimed the bound searched. The agent now puts a point
  before each read and write of an array's element, `paused before it writes an element of
  int[]`, bar the stores that fill an array the method has only just made, an initializer's or a
  varargs call's, and none in a constructor (decision 65).
- **The agent schedules blocking queues, parks and `StampedLock`s, and says what blocks for
  real.** A blocking queue's `put` and `take`, `LockSupport.park` and a `StampedLock`'s
  `writeLock` and `readLock` got a point but blocked for real, so correct code using them ended
  `stuck` after ten seconds instead of passing. They're now scheduled: what blocks but can be
  tried is tried, and tried again each time another thread has moved, and a park waits for its
  unpark, so correct code passes and a wait no thread will end is a deadlock, `waits for room in
  ArrayBlockingQueue #1`, `parks, and no thread will unpark it`. A read lock of a
  `ReentrantReadWriteLock` is held by many threads at once, and a lock taken by `tryLock` makes
  another wait for it. What still blocks for real, a `CountDownLatch` or a `SynchronousQueue`,
  is named when the run fails: `thread 1 is blocked in CountDownLatch.await, which proptastic
  doesn't schedule`, as proptastic's limit, not a deadlock in the code (decision 65).
- **The agent rewrites a whole package without breaking its loading.** Naming a package whose code
  makes its own subclasses, `timed ? new TimedBoard() : new GameBoard()`, failed the run with
  `LinkageError: attempted duplicate class definition for GameBoard`: to write the method's stack
  maps the rewriter loaded `TimedBoard`, which loaded `GameBoard` again from inside its own loading.
  It now reads what it needs to know of a class from the class's file, loading nothing, so a
  package's interfaces, records, sealed hierarchies and classes load in any order (decision 65).
- **The agent's scope can name one class.** `-javaagent:proptastic-agent.jar=com/example/Ledger`
  was read as a package, `com/example/Ledger/`, so it rewrote nothing and said nothing. A name
  whose last part starts with a capital is now that class and its nested classes; a package ends
  in `/`, `.` or `.*`, or is lower case, `com.example`, as before. A name no class that loaded
  matched is said once on stderr as the JVM ends (decision 65).
- **A fuzz search puts a compared int into `integers()` as that int.** An int's choices go 0, 1,
  -1, 2 and on, but a search put a value the code compared with straight in as the choice, so
  `x == 1000` drew -500 and `x == -1000` drew -2,147,483,148, and neither was tried. A compared
  number now goes into an `integers()` or `longs()` choice as the choice that draws it, 1000 as 1999
  and -1000 as 2000, bounded and `.excluding(…)` ranges among them. Five guided searches of 2,000
  tries each now find both (decision 71).
- **A corpus stays as committed when its elements have no `toString`.** `elements(…)` of values that
  print as Object's own toString, such as strategies or lambdas, keyed the domain by an identity
  hash that differs on every run, so `.proptastic/corpus/<property>/property.txt` showed as modified
  after each run and its entries as stale. Such a value is now keyed by its class's name, or as a
  lambda; values that print themselves are keyed as before, so no entry goes stale.
- **A rerun line in a Gradle module names the wrapper and the module.** A property failing in a
  multi-project build's `:api` printed `rerun: PROPTASTIC_SEED=0x… gradle test --tests '…'`, which
  missed the wrapper at the build's root and ran `test` in every module, failing in each one where
  no test matched. It now prints
  `./gradlew :api:test --tests '…'`, to run from the root: the wrapper when the root has one, and
  the project's path as the settings file gives it, `project(":api").projectDir = file("web")` too.
- **A failure keeps its trace when the JIT drops it.** When the smallest input's failure came from
  HotSpot's fast throw, the report showed an exception with no message and no stack, so it no
  longer said what failed or where. It now shows the message and stack of the latest failure of
  that bug that had them, such as `ArrayIndexOutOfBoundsException: Index 12 out of bounds for
  length 10`, beside the shrunk counterexample.
- **A null in a counterexample prints as `null`.** A failing input whose record held a null, such as
  `new Note("ann", null)`, threw a `NullPointerException` while the failure was written, and the
  counterexample was lost with it. It now prints, and its pin line is
  `.example(new Note("ann", null))`. A list, set or map holding a null still prints, with the seed
  to pin it, since `List.of` and `Map.of` can't hold one.
- **fuzz's worker takes the next property's search as soon as the last one ends.** The worker
  said a search's last line before it marked the search done, so a `FUZZ` sent right after that
  line could be answered `ERROR a search is already running`, and `fuzz` with more properties
  than workers could leave one unsearched. It's now marked done first.
- **A spec's invariants run once a failure, not once a shrink step.** Shrinking read each failing
  candidate's message to see whether it had one, and a step the spec didn't allow runs TLC for its
  `keeps` and `breaks` lines when its message is read, so a spec whose config names invariants ran
  TLC for every candidate that still failed, about 0.6 s each. The candidate's stack is read first
  now, and TLC runs once, for the failure shown, as the docs said.
- **The Gradle plugin runs the tests again when a spec changes.** A test reads `models/tla`'s
  specs, configs and graphs as it runs, but the test task didn't list them, so a spec or a graph
  that changed left the tests up to date. They're its inputs now.
- **Docs: a dead worker's lease expires alone.** The trading floor's `expire` moved the one clock
  on, so it expired every live lease too, where the spec's `Expire(o)` expires one; the docs'
  constants allow one approved order at a time, so the graph couldn't show it, and following the
  spec by TLC traces at larger constants did. Time now passes only once no live worker holds a
  lease, `.when(TradingFloor::noLiveLease)`, and the pages say why.

### Internal

- **The build holds the code to mutastic's checks.** google-java-format through Spotless, Error
  Prone and NullAway, every compiler and javadoc warning an error, locked dependency versions and
  a branch-coverage floor, run on every pull request. Commit messages follow Conventional Commits
  and 50/72, checked by a hook and in CI; `just` has the build's verbs, and `just merge` lands a
  pull request.
- **The vocabulary is a contract a test checks.** `contract/v1.json` holds VOCABULARY.md's words,
  decisions and allowed differences; `ContractTest` fails when a public name of the Java edition
  isn't one of its words or registered differences, when a word is missing, or when VOCABULARY.md
  doesn't show one.
- **Every draw is typed, end to end.** A choice sequence keeps each choice's bound from the try
  that drew it through the shrinker, a saved counterexample and a corpus entry, and domains draw only
  through their `Source`, which a test holds them to. The shrinker no longer pairs or swaps
  choices drawn under different bounds, such as a list's flag and its element, which saves runs.
- **Maven runs properties in CI.** `sample-maven/` runs properties through Surefire on the JUnit
  Platform against the library's jar, on JDK 17: `just maven`. It checks the rerun line Surefire
  gets (`./mvnw test -Dtest='Class#method'`), that it selects exactly one test, and that events go
  under `target/proptastic`.
- **`just start-here` says what the repository is.** A newcomer gets the problem proptastic solves,
  three commands to try, the main directories and what to read next, from `.github/start-here.txt`,
  as in mutastic. `just justfile-check` fails when the start-here text names a recipe or a path that
  isn't here.
- **A build per test framework.** `sample-frameworks/` holds a Gradle and a Maven build for each
  framework the docs cover. `just frameworks` runs them against the library's jar and writes what
  each printed beside it; `DocsTest` holds the guide's blocks to those files, and a CI job fails
  when a run prints something else.
- **The contract compares states by each edition's equality.** Steps on threads check that some
  order, one at a time, leaves a state equal to the one the threads left. The contract now says
  equal by the edition's own equality, and prints a state's text only when the steps have one, and
  `threw` only where an edition can tell a failure from a failed assertion. Java's binding is
  unchanged: a `toString` the state's type defines, and any `Throwable` but an `AssertionError`.
- **The contract's escapes and draw names fit every edition.** A pin line escapes in its own
  language's form, Java `‮`, Rust and Swift `\u{202e}`, so it still compiles where it's
  pasted; events escape as JSON does. A pin line names its draws when the edition knows them, as
  Java already does only when javac kept the names. Nothing Java prints changes.
- **The contract binds each edition's form of a rule.** `contract/v1.json`'s `editions` has a slot
  per edition, as mutastic's does, and fourteen `each` differences name what every edition binds:
  test identity, the rerun line, the work directory, colour, literals, escapes, draw names, the
  state's text and equality, `threw`, the step builder, steps on threads and the lock. Java's
  bindings are what it does; Rust's are written down and pending. `ContractTest` holds every
  edition with bindings to one for each difference.
- **`just docs-output` writes the pages' failures too.** A failure a guide shows is rewritten from
  what its property prints, with the seed its header names, as the coloured captures already were;
  `DocsTest` still fails while one differs.
- **The contract pins a model's JSON.** Decision 33 now says how every edition writes the values
  it sends a model and the answers it compares: whole numbers exact at any size, a sum type's
  variant tagged, a set compared as a set, an optional value or `null`, map keys as strings, and
  each edition's types in its `modelJson` binding. Two editions following one model send the same
  values; `FollowsTest` holds each.
- **The contract's rules no longer name Java's tools.** Gradle, Maven, IntelliJ IDEA, the JDK's
  locks and collections, google-java-format and nested types moved from the neutral rules into
  Java's bindings; records and accessors are worded so a struct or an enum fits too, and `Followed`
  is named as a tool, with Java's class as its binding.
- **The contract has the CLI's section.** `contract/v1.json` now holds the `proptastic` CLI that
  ships with Java's 1.0, in mutastic's shape: the five commands (`run`, `fuzz`, `explain`,
  `example`, `corpus`) with their exits and options, the CLI's own variables apart from the
  library's settings, the exit codes, the error codes (mutastic's where they mean the same), the
  help layout, and the stores each command reads and writes. Decisions 48 to 59 are its rules, and
  bindings E19 to E21 each edition's hosts, pinning and fuzz's search. `ContractTest` holds the
  section together, its stores to where the library keeps them, and VOCABULARY.md to naming every
  command and option.
- **The events and the manifest have JSON Schemas.** `contract/schemas/events/v1.json` describes
  `proptastic.events/v1`, a property's `property-passed` and `property-failed` and the CLI's
  `run-failed`; `contract/schemas/manifest/v1.json` describes `properties.json`. The contract pins
  each by its SHA-256, so the CLI and mutastic can keep a copy and check it, and `SchemasTest`
  holds every event and manifest the library writes to them, read strictly.
- **The contract has the CLI's error cases.** `errorCases` in `contract/v1.json` are the CLI's
  first captures: a command line for each kind of mistake the front door catches (a mistyped
  command or option, an option another command takes, a value an option can't take, a missing
  id or reason, words too many, a variable it can't use, no directory, no project, an edition
  that isn't released, two editions in one directory), each with its exit, its code and the
  first line of its `run-failed` event. `errorPlaces` says what `{dir}`, `{empty}`, `{rust}` and
  `{both}` stand for. proptastic-rs runs each case and holds the CLI to it.
- **The agent adds coverage probes, for coverage-guided fuzz.** `;coverage` after its packages,
  `=com/example/;points,coverage`, puts a probe at each method's entry and each branch target of the
  rewritten code, counted into `io.proptastic.Probes` by edge, each probe's id stable across runs,
  and says how many it added. Nothing reads them yet: the fuzz worker will (decision 66).
- **The contract pins the choices' text and golden counterexample ids.** `counterexamples` in
  `contract/v1.json` gives the choices' grammar with examples to read and to refuse, the
  counterexample file's lines, ids for six property and choices pairs and corpus entry names for
  five choices, which `ContractTest` checks against the store's and the corpus's own hashes. Every
  edition's contract test checks them, its `goldenIds` binding (E23); decision 67 says an id is
  made once and kept, and a corpus entry's name the same.
- **The proposals file has a schema, and a CLI's early errors are valid events.**
  `contract/schemas/proposals/v1.json`, pinned in the contract, describes
  `.proptastic/proposals.yaml`: each proposal's `id`, `property`, `at`, `code`, `pin`,
  `counterexample`, `found`, `when`, `seed` and `reason`, in mutastic's shape (decision 68). The
  events schema no longer requires `edition` on a `run-failed` the CLI writes before it has chosen
  an edition, as for a mistake in the command.
- **A coverage-guided search runs inside a property's `check`, for fuzz's worker.** Armed through
  `io.proptastic.Fuzzing`, a property's check changes its kept inputs' choices and keeps each input
  that reaches a new edge or a new hit count on one, from the agent's coverage probes, until its
  time is up; a failure shrinks and is saved as any other. A header of six codes that a million
  random tries miss is found in under a second (decision 69). The worker comes next.
- **Rust's CLI checks the golden counterexample ids.** proptastic-rs's contract test works out
  each golden id and corpus entry name, and reads, writes back and refuses each of the choices'
  texts, through the CLI's own readers, so Rust's `goldenIds` binding (E23) is kept.
- **The contract has `run`'s own error cases.** Three more `errorCases`, for what `run` catches once
  it reaches a Gradle build: a property's name the manifest doesn't have (`unknown-property`), a
  line with no `forAll` on it (`no-property-at`), and a build that fails before any property runs
  (`host-failed`, exit 3). `errorPlaces` says what `{registered}` and `{failing}` stand for.
  proptastic-rs runs each case and holds `run` to it.
- **Fuzz's worker, `io.proptastic:proptastic-fuzz`, for the CLI's coverage-guided fuzz.** The CLI
  starts it on the project's test class path with the agent adding coverage, and drives it over
  protocol 1: `FUZZ` runs a property's test through JUnit's Launcher with a search armed, answering
  `PROGRESS` each second, then `FOUND` with the counterexample's id, or `SEARCHED`; an input that
  hangs is written to `fuzz/hang-<hash>` and the worker ends with 3 (decision 70). `just install`
  installs it.
- **A search tries the values the code compared with.** In coverage mode the agent rewrites
  comparisons of two ints, of longs and `String.equals` to keep both sides while a search runs, and
  the search tries the most compared in its inputs: a header that must read FUZZ is found in about
  2,000 tries, where coverage alone stalled at FU after two million, and a name in about 20
  (decision 71).
- **The contract selects several Maven properties as Surefire reads them.** Java's `hosts` binding
  said several properties were joined by `+` in one `-Dtest`. Surefire joins only one class's
  methods with `+`, and classes with commas: `-Dtest='A#one+B#two'` runs `A#one` alone, and says
  nothing of `B#two`. The binding now says so, with Failsafe's `-Dit.test` in the same form, and
  `-Dtest='!*'` when only Failsafe's properties are chosen.
- **A proposal's value that spans lines is double-quoted.** In `.proptastic/proposals.yaml`, a
  stacked counterexample is written in double quotes with each line break as `\n`, so each proposal
  stays one line a key, as the Rust CLI writes it; the schema's test holds one (decision 68).
- **The docs say where their content comes from.** `docs/README.md` lists each kind of block, where
  it comes from and which test holds it; `DocsTest` holds the root README's blocks too, marked
  `<!-- output: … -->` as Markdown hides them.
- **The docs hold their widths and their version.** mutastic's width check, ported, fails a
  hand-written block line over 80 columns and lists output; the version a page shows comes from the
  build through `versions.ts`, and `VersionsTest` fails a page that types its own, or a sample or
  the README whose version isn't the build's.
- **The docs' spec tests no longer fail now and then.** Spec Reserve's `Expire` takes three steps
  on one order, so about 1 run of these tests in 1,500 drew none of it, and the "never came up"
  check failed it. They're seeded, so every build draws the runs the pages show.
- **The CLI's pin moves to its corrected corpus page.** proptastic-rs's corpus page now says a
  coverage-guided search keeps its inputs in `fuzz/kept/`, as decision 56 does, and the docs pin it.
- **The contract says the date, time, decimal and UUID words before their code.** `dates()`,
  `times()`, `dateTimes()`, `instants()`, `durations()`, `offsets()`, `.excluding`, `.on`, `.every`,
  `.inZones`, `decimals()`, `.places` and `uuids()` are in `contract/v1.json` as `planned`
  (decision 78), with their rules (decisions 79 to 82), the anchor, window and edge classes in its
  `calendar`, and each edition's types as E24. `ContractTest` refuses a planned word the Java
  edition already has, and checks the calendar's facts.
- **The contract says what an edition lacks, and what to use instead.** A difference of kind
  `absent` has a reason and a `substitute`, and `ContractTest` holds Java to it: no public name binds
  an absent item, every word a substitute names exists, and every row of the new `scalars` table
  has a type or an absent id per edition. Java's unsigned, 128-bit and platform-width integers are
  absent (J9, use `bigIntegers()` bounded), Swift's big integers too (S4). The table, the
  wide-choice rule with six golden choices, `floats()`, `bytes()` and `bigIntegers()` as planned
  words, how `with` names a field (E25) and one character (E26) are in (decisions 86 to 88).
- **The docs pin the CLI's corpus page that names `.proptastic/fuzz/`.** proptastic-rs's corpus page
  now says a coverage-guided search keeps its inputs beside the corpus, as decision 56 does, and the
  docs pin it.
- **The docs pin the CLI that names files by decision 90.** proptastic-rs finds each property's
  counterexample, event and corpus by the library's one naming rule, so `proptastic explain`'s card
  shown in the docs names `calendar.CalendarTest_novemberHas30Days__-873013e2.txt`.
- **The docs site deploys to Cloudflare Pages.** `.github/workflows/docs.yml` deploys main and
  each pull request that changes the docs to a preview, and a run by hand to docs.proptastic.io;
  until its two secrets are set, it builds the site, skips the deploy with a notice, and passes.
- **`just frameworks` leaves your `~/.m2` alone.** It installed the library's jars into the shared
  local Maven repository, where they could shadow a version you installed yourself, and Maven's
  wrapper and the builds' downloads went there too. It now uses `build/frameworks-maven`, for Maven
  and for Gradle's `mavenLocal()`; `scripts/install.sh` takes a repository to install into.
- **The spike's leftovers are gone.** The fluent spike's two results write-ups, `RESULTS.md` and
  `RESULTS-CORPUS.md`, and `sample/`, the Gradle build it ran mutastic on, which nothing builds or
  tests now (mutastic keeps its own proptastic sample), are removed, as is a Maven build's output
  under `sample-maven/target` that was committed by mistake. That output had kept
  `SurefireProperties.eventsGoUnderTarget` passing on a file named the old way; it now looks for
  the events file decision 90 names. `VOCABULARY.md` links the docs pages in place of design notes
  on one machine.
- **The build plugins' commands start in Java.** A module, `proptastic-commands`, reads what the
  library leaves (the manifest, the events, the counterexamples, the corpus and the proposals) and
  pins an example as proptastic-rs's CLI does, with the same words for a file it refuses, held to
  proptastic-rs's own fixtures, and each command's options to the contract's (decision 102). The
  Gradle and Maven plugins will run the five commands on it, with no native CLI.
- **The build plugins' run summary, formats and reports.** `proptastic-commands` writes what
  `proptastic run` prints, in each format, and proptastic's own reports, `report.json`,
  `index.html` and `report.sarif`, from the files a run leaves, as proptastic-rs's CLI writes them:
  the CLI's own captures in its docs print the same, byte for byte. Each command it offers is
  written the build's way, a Gradle task or a Maven goal, or the CLI's (decision 102).
- **The build plugins choose properties and read a run as the CLI does.** `proptastic-commands`
  picks the properties `--only` and `--at` name, with the CLI's words and the line again when one
  names nothing, and turns what a build left into `run`'s answer: the events since it started, the
  properties a first run registered, a build that failed before any property did, and the reports
  (decision 102).
- **A release is one tag and one approval.** `.github/workflows/release.yml`, mutastic's, takes a
  pushed `vX.Y.Z`: it builds, signs and checks what ships, uploads it to Maven Central unpublished,
  and drafts the GitHub release; approving the `release` environment publishes it to Central, the
  Gradle plugin to the Plugin Portal, and the GitHub release. A pull request that changes the
  release runs it dry, signed with a key made for the run, uploading nothing. `just
  release-prepare` makes the release commit; RELEASING.md has the steps.
- **Each test has folders of its own.** proptastic's tests shared `build/proptastic-test` and the
  project's `.proptastic/corpus`, so a test could replay a counterexample or corpus entry another
  test, an earlier run or a run against a mutant left there, and a setting a runner or a stopped
  test left set held for every test after it. mutastic, which turns shrinking off while it runs
  mutants, saw the tests of shrinking fail on the unchanged code and threw away what they caught.
  `OwnFolders` now gives each test fresh folders and the settings its JVM was started with;
  `LeftoversTest` plants leftovers where the tests once looked, and CI runs the tests a second
  time in the same tree and fails if any ends otherwise.
- **The tests that count what was drawn no longer fail now and then.** How often each alternative
  of a regular expression comes up, the average length of a repeat with no most, and what the
  Kotlin data class tests count of their draws were drawn from a fresh seed on each build, so a
  count that is only likely could miss its bounds, as one did on CI. They're seeded now; no bound
  was loosened.
