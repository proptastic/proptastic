# Working on proptastic

proptastic is property-based testing for Java, one edition of a library with one vocabulary
across Java, Rust and Swift: `forAll(lists(integers())).example(List.of(0, 0)).check(xs -> …)`,
inside a plain `@Test`. [VOCABULARY.md](VOCABULARY.md) is the vocabulary and the rules for what a
failure prints; [contract/v1.json](contract/v1.json) holds the same words, decisions and
registered differences in a form a test can check (`ContractTest`). This file is the conventions the code is held to, and why. Most are enforced by the build;
the rest are judgement, written down so they're designed around rather than met as a build
failure. They're mutastic's, so a habit learned in one repository holds in the other.

Use `just <verb>`: `just --list` shows them. Run `just check` before a pull request; `just ci` is
what CI runs. Call `./gradlew` directly only when no recipe exists. The words are mutastic's
where both have them, so a command learned there works here.

## Build

```sh
just setup     # once per clone: the repo's hooks
just start-here # what the repository is, how to try it and where things are
just check     # compile, Error Prone and NullAway, format, Checkstyle, javadoc, tests, and
               # the branch-coverage floor (79%, target 85%)
just fmt       # format the code
just lint      # the checks without the tests
just test     # the unit tier: every module's unit tests
just test --tests '*OutputTest'  # one class's tests
just integration  # the integration tier: TLC, models, builds, the worker, threads
just coverage  # build/reports/jacoco/test/html
just failing   # the showcase properties that fail on purpose: shrinking and the pin line
just lock      # after changing a version: rewrites gradle.lockfile
just docs      # the docs site at localhost:4321, reloading as you edit
just docs-build  # the docs site into docs/dist, failing on a broken link
just docs-output  # the generated pages' data again, from the code: read the diff
```

### Test tiers

A test that starts a process or waits on a thread costs the same on every run, and mutastic pays
it again for each mutant the test reaches. So the tests are in two tiers, by what they do, not by
what they're for.

A **unit** test, in `src/test/java`:

- starts no child process: no TLC, model process, Gradle or Maven build, fuzz worker JVM, `lake`,
  `git` or docker;
- opens no network connection;
- never sleeps or waits on the wall clock: no `Thread.sleep`, timed park or timed `wait`, which
  rules out threads run on a real schedule (`.threads(n)`);
- reads checked-in test resources and fixtures, and writes only under a temporary folder or the
  build directory, caches included.

Every other test is an **integration** test, in `src/integrationTest/java`. What a test calls
counts as its own: one that calls a helper that starts a process is an integration test.
`UnitTierTest` (`src/tiers`), in every module's unit suite, holds each to that. It follows the
calls each unit test class can make, through proptastic's own code, and fails naming the test and
the path to the first process, connection or wait it reaches. A class whose tests are mostly
unit can be split in two, the tests unchanged. `just test` runs the unit tier, `just integration`
the integration tier, and `just check` and CI run both; coverage counts both. mutastic runs both
against each mutant (`--suite=allTests`) until the unit tier catches as much on its own.

Each test gets folders of its own for what proptastic saves and reads back, and starts from the
settings its JVM was started with: `src/isolation`'s `OwnFolders`, which every test source set
has. A test never reads what another, an earlier run or a run against a mutant left, and
`LeftoversTest` plants such leftovers to hold it to that. CI runs the tests a second time in the
same tree, `sh scripts/test-twice.sh --again`, and fails if any ends otherwise.

The docs site is Astro Starlight, in `docs/` (`just setup` installs its packages). Its pages show
code from `src/docs/java`, which `just check` compiles and runs; `DocsTest` fails when a page's
code block or failure output drifts from that code. The Settings page is generated from the
`Setting` table the library reads its settings through: a change to a setting runs
`just docs-output`, and `SettingsPageTest` fails until it has. A new setting goes in that table,
never as a `System.getProperty` of its own, so it gets its environment variable and its line on
the page. The pages document main while readers install a release, so a word, setting or decision
an edition's latest release lacks carries `<NewIn item="…" />`, a badge saying the release it
comes in; the build fails on a page that names one without it, and a release empties the badge
(docs/README.md, "New in a release").

The API's doc comments are Markdown, `///` (JEP 467): javac reads them under `--release 17` and
JDK 25's javadoc renders them, so the source reads as javadoc.io does (decision 186). Each
```` ```java ```` block in one is an example `docsTest` runs, as it runs the pages' code:
`writeDocExamples` writes each as a test of the docs' source set, its statements a test's body with
`Proptastic`'s, `Bounds`' and `Internet`'s words and JUnit's assertions imported, so an example
that stops compiling or passing fails `check`. Each word of the vocabulary has one, in a comment of
a declaration that spells it, and the build fails on a word without; a block that isn't to run is
fenced as ```` ```text ````.
`checkDocComments` fails a public declaration with no comment, in either form, as Checkstyle reads
only `/** … */`.

Models go where proptastic looks for them: TLA+ specs in `models/tla`, a Lake project in
`models/lean` (VOCABULARY.md's "Where models go"). The guides show them, and `check` runs both,
each only when its sources change. TLC is fetched by the build, pinned by checksum. A spec with a
config of its own name, `Reserve.tla` and `Reserve.cfg`, is one a stateful test follows: `tlc`
dumps its graph, and `check` fails until `models/tla/Reserve.dot` is that graph. A spec with more
than 10,000 states, `BigCounter.tla`, gets none, and its tests follow it by TLC traces. `tlcDesigns`
checks each design's config, and `check` fails until `models/tla/designs/*.txt` is what TLC found
(copy `build/tlc-designs/*.txt` over it and read the diff). Lean needs
[elan](https://lean-lang.org/install), so `lake` is on the PATH: it installs the Lean
`lean-toolchain` names, and `leanModel` runs `lake build`, which checks every proof and builds
the model the guide's property follows. CI pins the same Lean by checksum and caches the build.

The library is built for JDK 17, the oldest a project using it can have, and its tests run on 17.
It's compiled on 25 with `--release 17`, because Error Prone needs 21 or later; Gradle runs on 25
too (`gradle/gradle-daemon-jvm.properties`). Gradle downloads both JDKs.

`sample-maven/` runs properties through Maven's Surefire on the JUnit Platform: `just maven` builds
the jar, installs it in the local Maven repository, runs the sample's properties, then the one test
a rerun line names.
`sample-frameworks/` is a build per test framework (JUnit 5, JUnit 4, TestNG, Kotest, Spock, Kotlin
and a plain `main`), each with a Gradle and a Maven build. `just frameworks` runs each under both and
writes what it printed to `gradle.txt` and `maven.txt` beside it, which the docs page "With your test
framework" shows and `DocsTest` holds it to; CI runs `just frameworks check`.

## Code conventions

Formatting follows the [Google Java Style Guide](https://google.github.io/styleguide/javaguide.html),
applied by google-java-format through Spotless: that is the spec, not taste.

1. Every warning fails the build. A warning nobody acts on hides the next one.
2. One formatter, pinned to an exact version. Layout is not a conversation.
3. A snippet must stand alone. Code is read without its imports or its file: in a review, a chat,
   an article. Prefer the form that survives being torn out.
4. Limits are set where the code already is, then held. A limit above the code is one you have
   already failed.
5. When something exceeds a limit, split it and name the pieces. Don't raise the bar, and never
   lower a floor (coverage) to make a build pass: fix what moved it.
6. A check earns its place by finding something worth fixing.
7. When you reject a rule, write the reason beside the rule, not in a suppressions file. A
   `@SuppressWarnings` carries a comment above it saying why the check is wrong there.
8. Name and structure carefully; let the formatter handle whitespace.
9. Boundaries are asserted in tests, not described in comments.
10. A test that skips when its inputs are missing has checked nothing. `BoundNamesTest` compares how
    a number is written with the contract's model, a program `scripts/fetch-serve.sh` fetches and
    `contract/serve/SHA256SUMS` pins, given as `PROPTASTIC_TEST_SERVE`. There's none for every
    system, so elsewhere it's reported skipped, but CI on Linux fails it without one.
11. A line should read as a sentence. Name locals for what they hold, in words: no single
    letters but a loop index. A lambda's parameters are words too, and in a check they're what
    the failure prints (`xs = [0, 0]`), so name them as the reader should see them. Use `var`
    when the right-hand side names the type.
12. Name what you'd otherwise repeat or imply. A stream of three or more stages inside a bigger
    method becomes a private method named for what it returns.
13. Say what the collection is. `contains` followed by `add` means a `Set`.
14. Name every regex group, including the ones nothing reads back. Never read a group by number.
15. One concern per type.
16. Methods fit a screen: 25 lines, a cyclomatic complexity of 10, and 4 parameters, as
    mutastic's Checkstyle holds them (`config/checkstyle/checkstyle.xml`). Past 4 parameters is a
    type waiting to be named. The one exception is the fluent vocabulary's typed arities
    (`Proptastic` and every `PropertyN`: one parameter per draw, each of its own type, which
    varargs would lose), written beside the rule.
17. Null is a compile error in every package (`@NullMarked`, checked by NullAway). Say
    `@Nullable` where a null is meant.
18. Commits follow Conventional Commits and 42/72: `type(scope): subject` in at most 42
    characters, imperative and lower case; a blank line; then a body wrapped at 72 that says why.
    The diff already says what. The types are `feat`, `fix`, `docs`, `test`, `refactor`, `perf`,
    `build`, `ci`, `chore` and `revert`, with `!` or a `BREAKING CHANGE:` footer for a breaking
    change. The scope, optional, is the area: `core`, `domains`, `output`, `corpus`, `contract`,
    `sample`, `ci` or `release`. `.githooks/commit-msg` checks each message (`just setup` turns
    it on), and CI checks every new commit. Commits before the hook was added aren't checked.
    `.githooks/pre-commit` formats the staged Java (`spotlessApply`, re-staged), so a commit
    can't carry a format violation CI would fail; one that stages no Java skips it.

    A pull request's title becomes its squash merge's subject with " (#<number>)" added, so keep
    it to 50 less that suffix; CI checks it. Merge with `just merge <number> [body-file]`
    (`.githooks/merge-pr`), never `gh pr merge` by hand: it checks the whole message, body
    wrapped at 72, and once every check passes squash-merges the pull request, or, once main has
    a merge queue, adds it to the queue. The body file becomes the squash commit's body, so end
    it with any `Co-Authored-By:` trailers.

## proptastic's own rules

- **Clean-room.** No other property-testing library's code is read, copied or run to write
  proptastic. Words and ideas come from VOCABULARY.md and its design notes.
- **One vocabulary.** A public name is the same word in every edition, cased as each language
  cases it (`forAll`, `for_all`). A name that differs is listed in VOCABULARY.md's "Allowed
  differences", with the reason, and in the contract's `differences`. A public name goes into
  VOCABULARY.md and the contract's `words` in the same pull request; `ContractTest` fails on one
  that's in neither, and on a word the Java edition lacks. A name not yet decided is a `pending`
  difference.
- **The failure message is a contract.** mutastic parses it: the counterexample on the line two
  spaces in, the stacked form, the `0x` seed. `OutputTest` holds each rule VOCABULARY.md's
  "Failure output" sets; a change to what a failure prints changes VOCABULARY.md first, then
  mutastic's parser, as one contract pull request.
- **A seed draws the same inputs.** The random stream is keyed on the test's signature, never its
  class, so mutastic's renamed copies of a test draw what the original drew. A change to what a
  seed draws changes what every printed rerun line reproduces: its changelog entry says so.
- **What isn't the API is `@Internal`.** A public type or member that only proptastic's own code
  calls (rewritten code, fuzz's worker, generated step builders, the commands) is marked
  `io.proptastic.Internal`: it may change in any release, and the API reference leaves it out.
  Everything else public in `io.proptastic`, `bounds`, `serials` and `paths`, and the five types of
  `core` a test holds, is kept from one release to the next, but for provisional words (decision
  83). `InternalTest` holds the reference, `core` and the mark to one line, and the agent's
  `InternalCallsTest` holds what rewritten code calls to it.
- **Escape what can't be seen.** Values, pin lines and events escape control, format and bidi
  characters, so a drawn string can't hide or reorder what a person or an agent reads.
- **The changelog is files until a release.** An entry is `changes/<section>/<slug>.md`, the entry
  exactly as `CHANGELOG.md` will show it ([changes/README.md](changes/README.md)); never edit
  `CHANGELOG.md` outside a `chore(release)` commit.
- **Main's required checks are a script.** `scripts/protect-main.sh` lists them, and `--check`
  says whether main still matches it. Rename a required job there too, or no pull request can
  merge. Applying it is Brian's.
