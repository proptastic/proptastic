# Proptastic vocabulary

One vocabulary for Java, Rust and Swift. Casing follows each language: `forAll` / `for_all`, `atLeast` / `at_least`. Those count as the same word. Any other difference must be listed under "Allowed differences" below, with the reason.

This file is the readable spec. [contract/v1.json](contract/v1.json) holds the same words, rules and differences in a form a test can check. Java's `ContractTest` holds the edition's public names to it, and holds this file to it too: every word and type the contract has must appear here in `code`. Change the two together.

The docs' [Vocabulary](https://docs.proptastic.io/reference/vocabulary/) page shows it in use. Brian's rules:
- one vocabulary across all three languages;
- no `gen` / `Gen` anywhere;
- keep generic words (Size, Example, tries…); no renames made just to avoid other libraries;
- glanceable: what's drawn, what's pinned and what's checked, read top to bottom.

## The shape

The chain runs inside each language's own test marker: `@Test`, `#[test]`, or Swift Testing's `@Test`.

```java
@Test void sortKeepsSize() {
    forAll(lists(integers()))
        .example(List.of(0, 0))
        .check(xs -> assertEquals(xs.size(), sort(xs).size()));
}
```
```rust
#[test] fn sort_keeps_size() {
    for_all(lists(integers::<i32>()))
        .example(vec![0, 0])
        .check(|xs| assert_eq!(xs.len(), sorted(&xs).len()));
}
```
```swift
@Test func sortKeepsSize() {
    forAll(lists(integers()))
        .example([0, 0])
        .check { xs in #expect(xs.sorted().count == xs.count) }
}
```

## Words

| Concept | Word | Notes |
|---|---|---|
| start a property | `forAll(d1, d2, …)` | Java: overloads up to 6 draws. Rust: one draw, or a tuple `for_all((a, b))`. Swift: parameter packs. |
| run it | `.check(closure)` | Runs now. Throws or panics with the shrunk counterexample. |
| pin one example | `.example(v)`, or `.example(a, b)` with several draws | Rust: a tuple `.example((a, b))`. Examples run first, don't count toward tries, never shrink. |
| pin many | `.examples(collection)` | The same typed list can feed a test framework's own source (Java: `@FieldSource`). |
| number of tries | `.tries(n)` | |
| every value | `.exhaustively()` | Every value the draws can take, once each, the simplest first, in place of random tries: a pass prints `<test> passed every value, all 40`. Draws with more than 100,000 values are refused; `require` is exact over them. A random pass over draws with no more values than its tries hints `this draws 40 values: .exhaustively() checks them all` (decision 47). |
| seed | `.seed(n)` | Also read from outside: `PROPTASTIC_SEED`. |
| skip an input | `assume(condition)` inside the closure | Discards the try. |
| label a try | `classify(condition, "label")` inside the closure | Distribution report. |
| score a try | `target(score)`, `target(score, "label")` inside the closure | From a quarter of the way in, the tries start from the best-scoring so far, joined to another good one or with a few choices changed, keeping what scores higher, so a counterexample at the high end of a score can be found (decisions 62 and 176). |
| ask for a share | `require(10, condition, "label")` inside the closure | Counts as `classify` does, and fails the run when the share is surely below 9%, nine tenths of what was asked, and is enough when surely at or above it, sure to `PROPTASTIC_CERTAINTY`, one in a billion: unsure, it draws more tries, doubling up to 64 times as many, and still unsure, the label is incomplete, reported on a pass, a failure with `PROPTASTIC_INCOMPLETE=fail` (decisions 45 and 107). |
| a comparator's laws | `forAll(domain).checkOrdering(comparator)` | Ends a one-draw chain as `.check(…)` does, so `.tries`, `.seed` and the rest apply: three values `a`, `b`, `c` from the domain, each later one drawn again from the one before one try in 4, and near it one in 4, a letter's case swapped, the next double or one choice moved, so equal and nearly equal values meet. `reflexive`, `antisymmetric` and `transitive` fail it; `consistent with equals` warns, as `BigDecimal`'s order breaks it on purpose. Pin with `.example(a, b, c)`, which only the laws take. Rust `for_all(domain).check_ord()`, or `.check_ord_by(cmp)` for a closure's order, pinned with `.example_abc(a, b, c)` (R54). Replaces `orderLaws`, before any release (decisions 150, 171 and 172). |
| equality's laws | `forAll(domain).checkEquals()` | Drawn as `checkOrdering` draws: `reflexive`, `symmetric`, `transitive`, `hash` (equal values hash the same) and, in Java, `null`. Rust `for_all(domain).check_eq()`, for a type that's `Eq + Hash + Debug`. Replaces `equalityLaws` (decisions 151, 171 and 172). |
| provenance of an example | `.via("text")` after `.example(…)` | `mutastic:` prefix reserved. |
| key a property's corpus | `.id("text")` | The corpus is keyed on it, not the test's name, so renaming the test keeps its entries (Brian, 26 Nov). |
| producer type | `Domain<T>` | |
| custom domain, combined | `domain(d1, d2, …, constructor)` | e.g. `domain(symbols(), quantities(), sides(), Trade::new)`. Rust: `domain_of((d1, d2, d3), \|(a, b, c)\| Trade { … })`; Swift: `domain(d1, d2, d3) { a, b, c in Trade(…) }` or `domain(d1, d2, d3, into: Trade.init)`. Docs lead with this in Java. |
| custom domain, named | `domain(source -> …)` with `source.draw(domain)` | The handle's type is `Source` (Brian, 24 Nov; not `Draws`). e.g. Rust `domain(\|d\| Trade { quantity: d.draw(1..=1_000_000), … })`. Docs lead with this in Rust and Swift, where field names sit beside their domains. Both forms exist in every edition. |
| dependent values | `.flatMap(v -> domain)` | Only when one value decides another's domain, e.g. a size then a list of that size. |
| by type | `any(T.class)` / `any::<T>()` / `any(T.self)` | Rust/Swift: `Arbitrary` trait/protocol behind it. Java: every primitive, `BigInteger`, the `java.time` types and primitive arrays, records, enums, and sealed types as a `oneOf` of what they permit, in the order the `permits` clause names them (decision 84). |
| a component's own domain | `any(Trade.class).with(Trade::quantity, d)` | Named by the accessor, so it compiles and refactors. Reaches its record however deep. A component the type never holds is refused. Kotlin: a data class's property, `.with(Line::quantity, d)`, from `proptastic-kotlin` (decision 44). |
| integers | `integers()` | Java adds `longs()` (allowed difference). Rust `integers::<i64>()`, Swift `integers(Int64.self)`. |
| others | `doubles()`, `floats()`, `booleans()`, `strings()` | Unbounded `doubles()` and `floats()` draw `NaN`, the infinities, `-0.0` and the smallest subnormal one try in 16; `.finite()` or any bound leaves them out. `floats()` draws in its own range, so `Float.MAX_VALUE` is an end. |
| collections | `lists(d)`, `sets(d)`, `maps(k, v)`, `optionals(d)` | Each returns the language's native type (E28): Java `ArrayList`, `LinkedHashSet`, `LinkedHashMap`, `Optional`; Rust `Vec`, `HashSet`, `HashMap`, `Option`, the BTree kinds by type. A set or map prints in a stable order, so the same seed prints the same report: Java's in the order drawn, Rust's by how each element or key prints (decision 114). |
| pick | `elements(a, b, …)`, `oneOf(d1, d2, …)` | Rust: `elements([..])`, `one_of((d1, d2))`. Each is as likely as the others. |
| weigh a pick | `oneOf(weighted(3, d1), d2)` | Drawn in proportion to its weight; a part without one weighs 1. A part, not a pair: no separate `frequency`. The first part is still the simplest. |
| transform | `.map(f)`, `.filter(p)` | |
| leave values out | `.excluding(0)`, `.excluding(a, b, …)` | On any domain, by `equals` (decision 92). Whole numbers, `elements` and dates step over them by index, so none is drawn and no shrink lands on one; any other domain rejects one as `filter` does, and the discard health check counts it. A value the domain can't draw is no matter; leaving none is refused. In Java, like `.edges`, bounds go before it; where a bound can follow it, the bound keeps what was left out. Rust `.excluding([0])` (through `IntoExcluding`), Swift `.excluding(0)`. |
| edge values of your own | `.edges(a, b, …)` | Drawn one try in 8, on top of the domain's own edges. On any domain, so it ends a chain: bounds go before it. A counterexample at an edge shrinks among the edges, toward the first, then to the smallest value that fails, an edge or not (decision 80). |
| how to write a value as source | `.writtenAs(value -> "…")` | For a type the edition can't write itself: `money().writtenAs(amount -> "Money.parse(\"" + amount + "\")")` pins `.example(Money.parse("USD 0.01"))`, not the seed. Draws exactly as the domain does. A value keeps its form inside a record or collection and through a `map` that returns it unchanged; a value `map` makes anew has none (decision 95). Rust `.written_as(…)`. |
| name a draw | `.named("low")` | For output only: the counterexample line, `fails for any`, the `sizes` table and a pin's `/* low */` comment; wins over a name the edition reads, and works where none can be (decision 141). |
| a stateful test | `steps(State::new)`, then `.step`, `.when`, `.invariant` | Its type is `Steps<S>`. Run as `forAll(steps).check()`, with `.tries`, `.seed`, `.id` and `.example` as on any property. The model goes in the state object (Brian, 30 Nov). |
| one step | `.step("deposit", d1, d2, (state, a, b) -> …)` | A name, a domain for each argument, and what it does. Java: overloads up to 6 domains. A step's own assertions check that one step. What each place takes is an `Argument`: a domain, handles (decision 105), or `fromState(…)` (decision 106). |
| a precondition | `.when(state -> …)` | On the step before it: skipped when it doesn't hold. A precondition on the step's arguments is `assume(…)` at the start of its body, which skips that step, not the try. |
| an argument from the state | `.step("withdraw", fromState(account -> longs().atLeast(1).atMost(account.balance())), …)` | The domain the state gives as the run reaches the step, so each value drawn is one it can take, in place of `assume` throwing most away. The step's precondition is checked first. Shrinks as any draw. On threads, the domain sees the state the first steps left (decision 106). |
| an invariant | `.invariant("money is conserved", state -> …)` | Holds at the start and after every step; named, so a failure says which broke. |
| steps as records | `steps(State::new, any(Operation.class), (state, op) -> op.applyTo(state))` | One step whose argument is the record: printed and pinned as the record. |
| pin a run | `.example(step("deposit", "alice", 1L), …)` | `step(name, arguments…)`; for record steps, the records themselves; for generated steps, `deposit("alice", 1L)` with `import static bank.BankingStep.*`, which the pin's note names. |
| values a step makes | `var accounts = handles("account")`, then `accounts.keep(bank.open())` inside a step | The type is `Handles`. In an argument's place, `.step("deposit", accounts, amounts(), …)`, draws one the run kept and hasn't dropped (`accounts.drop(account)` inside a step), the first kept the simplest; with none, the step is skipped. Printed `var account1 = open()`, then `deposit(account1, 5)`; pinned `step("deposit", handle("account", 1), 5L)`, or, where a step builder names the handles, `deposit(account(1), 5L)` and `step("close", account(1))` (decision 105). Shrinking that deletes the step that kept one rebinds or skips the steps that used it (decision 105). On threads, a thread draws the handles the first steps kept. |
| steps from an interface | `@StepBuilder interface Banking { void deposit(String to, long amount); … }` | The type is `StepBuilder`. Generates `BankingSteps.steps(Accounts::new).deposit(people(), amounts())`, a `Steps` with a typed method per step, and `BankingStep.deposit("alice", 1L)` to pin one, so a renamed step or changed argument breaks at compile time (decision 38). A value steps make is marked `@Handle("account")` (the type `Handle`): on a method, the step keeps what it returns; on a parameter, the step draws one, its generated method taking no domain for it; `BankingStep.account(1)` names one in a pin (decision 105). Optional: hand-written steps stay first-class. Java: an annotation processor in the jar, on the annotation processor path. |
| follow a model | `.follows(model, (a, b) -> answer)` | In place of `.check`: the code's answer must be the one the model allows. One word for every kind of model (Brian, 30 Nov): a function model allows one answer, a spec a set. The type is `Model`. |
| a model | `lean("Trading")`, `command("python3", "model.py")` | Any process that speaks the model protocol (decision 33); in Java, `java(TheModel.class)` (J10, decision 104); `spec(…)` for a TLA+ spec (decision 34); `bend(…)` later. Named without a path, found where models go (decision 36); `lean(Path.of("lean"), "desk-model")` names a project. |
| a TLA+ spec | `forAll(steps).follows(spec("Reserve", state -> Map.of(…), state -> within))` | Its type is `Spec<S>`. The graph TLC dumped, `models/tla/Reserve.dot` (decision 36), or one at a path, `spec("Reserve", Path.of("reserve.dot"), …)`, with a `last` history variable, which proptastic's `Followed` tool (Java: `io.proptastic.tla.Followed`; each edition's in E31) adds to a spec written without it (decision 34). Every action must come up; a state outside the constants left the model, counted, not failed. A spec past 10,000 states has no graph, and with none beside it, its steps go to TLC once the runs are done, each distinct step once, at the config's constants: the pass reads `(TLC traces: 673 steps, 16 distinct)` (decision 110). |
| an outcome the draws can't reach | `.unreachable("breach", "why")` | Every outcome the model names must come up, or a pass fails; this excuses one, printed with the pass, and fails if it comes up after all. |
| a health check that's fine | `.allow("filter", "why")` | The run's first 100 random draws are checked: `filter`, more than 3 in 4 tries discarded or values a filter drew rejected; `large`, more than 1 in 4 draws over 10,000 choices; both fail the run. `slow`, drawing them took over a second, only warns, and names costly work in a `map`, `filter` or `flatMap` first, then the sizes; so does `nondeterministic`, when up to 10 passing tries and 10 shrink candidates, run again from their choices, give another outcome (decision 160). Allowed, a check isn't made (decision 46). |
| defaults per try, Java | `forAll(…).ambient().check(…)` | Each try under a drawn default locale (`Locale.ROOT`, tr-TR, de-DE, ar, th-TH-u-nu-thai) and zone (`calendar.zones`), put back after; a failure names them. Opt-in, and Java's alone: Rust and Swift format the same everywhere (decision 162). |
| steps on threads | `forAll(steps).threads(2).check()` | The same `Steps`, run on n threads sharing one state. Each try draws every thread's steps and runs them on every schedule with at most 2 preemptions, fewest first; only one thread runs at a time, switching at points proptastic sees (decision 39). Names confirmed by Brian (2 Dec). |
| what a step saw | `record(account.withdraw(amount))` inside a step | On threads, the steps one at a time must give the same values, in some order that keeps real time (linearizability). A static call, so steps stay `void`. Anywhere else it does nothing. |
| a lock proptastic schedules | `lock("account")` | A lock for the state (Java: a `ReentrantLock`): taking it is a point where another thread may run; a thread asking for it while another holds it waits, and a deadlock is named. Plain off a schedule. No conditions yet. |
| switch points in plain code | `-javaagent:proptastic-agent.jar=com/example/` | An optional agent rewrites the named packages so `.threads(n)` switches before their field reads and writes and their arrays' elements, at their monitors, locks, waits and signals, their blocking queues' puts and takes and their parks, and before their concurrent calls and VarHandle accesses: races in code written the plain way are found, named `paused before it writes Counter.count` and `monitor of Transfers.london`. Its code calls `Points` (Java: `io.proptastic.Points`). Java: JDK 24 or later in the test JVM (decision 65). |
| coverage for fuzz | `-javaagent:proptastic-agent.jar=com/example/;points,coverage` | The same agent adds a probe at each branch, counted into `Probes` (Java: `io.proptastic.Probes`), each probe's id the same in every run; fuzz counts branches reached over branches loaded (decision 66). |
| steps before the threads | `.example(first(step("deposit", 100L)), thread(…), thread(…))` | Each try of `.threads(n)` takes some steps on one thread first, then the threads'. A step's part is drawn before it, so shrinking moves a step that needn't overlap from its thread to `first`, and a failure shows the fewest steps on threads. Handles and `fromState` work on threads: drawn on the state the first steps leave (decision 109). |
| pin steps on threads | `.example(thread(step("withdraw", 60L)), thread(step("withdraw", 60L)))` | One `thread(…)` per thread, each step pinned as on one thread: by name, or typed for generated steps, `thread(withdraw(60L))`. Every schedule is tried for a pin, so it holds no schedule. |

## Where models go (decided by Brian, 1 Dec 2026)

Models live at the top of the project, beside `src`: a model is a design document people read, and
more than one test can follow it, so it isn't kept in a test source set. A model named without a
path is looked for there, in every edition (decision 36).

| Path | What's there | Named by |
|---|---|---|
| `models/tla/<Name>.tla` | a TLA+ spec | |
| `models/tla/<Name>.cfg` | the config TLC checks it by, its own name, as TLC reads by default | |
| `models/tla/<Name>.dot` | the state graph TLC dumped from it, up to 10,000 states; none past them (decision 110) | `spec("<Name>", …)` |
| `models/lean/` | a Lake project | |
| `models/lean/.lake/build/bin/<program>` | a model's program, as `lake build` leaves it | `lean("<Name>")` |

- **The program's name** is the model's in lower case, a hyphen where a lower-case letter or digit
  meets a capital: `lean("Trading")` runs `trading`, `lean("TradingDesk")` `trading-desk`, as
  `lake new` names a program.
- **The directory** is the one the tests run in: the project's, or the module's in a build of
  several. `PROPTASTIC_MODELS` moves it.
- **A Lean model that can't start** (decision 179), as Lean isn't installed or `lake build` hasn't
  run, skips the property, visibly, naming the model and `lake build`, rather than failing it;
  `PROPTASTIC_MODEL_UNAVAILABLE_SKIP=off` fails it, and is the default under `CI`. A model that
  starts and then goes wrong still fails, and TLC's notes that invariants or steps weren't checked
  are as they were.
- **A path still works:** `spec(name, graph, …)` and `lean(project, executable)`.
- **A build that checks models** finds them there with no list of its own: a spec with a config of
  its own name beside it is followed, so TLC checks it and dumps `<Name>.dot`, unless it has more
  than 10,000 states, when it has none and its tests follow it by TLC traces; a Lake project in
  `models/lean` is built. The Gradle plugin is such a build (decision 103): `proptasticTlc` writes
  each spec's `<Name>.dot` beside it, `proptasticTlcCheck` (run by `check`) fails until the one there
  is the graph TLC dumps, `proptasticLakeBuild` runs `lake build` before the tests, and the tests get
  `PROPTASTIC_TLC` set to the TLC the plugin fetched, pinned by checksum. The Maven plugin's goals
  are `proptastic:tlc`, `proptastic:tlc-check` (at `verify`) and `proptastic:lake-build`.

## A model's JSON (decision 33)

A model is followed from any edition, so each writes the try's values and reads the answers the same way. Each edition's `modelJson` binding (E15) says which of its types is which.

- **Numbers:** whole numbers are one type, exact at any size, so a model prints every digit and reads every one; others are 64-bit floating point.
- **Records and structs** are objects of their components; an enum without data is its name.
- **A sum type** (a sealed interface's records, a Rust enum carrying data) is tagged with its variant: `{"Deposit": {"amount": 5}}`, or `"Close"` for a variant without data. That's the form Lean's derived `ToJson` and serde's default write, so two variants with the same components differ.
- **A date or a time** is its ISO 8601 text: `"2000-02-29"`, `"PT25H"`, `"+05:30"`.
- **An optional value** is its value, or `null`.
- **Lists and tuples** are arrays, in order.
- **A set** is an array in an order a model mustn't rely on, and an answer that's a set is compared as one: the same members in any order.
- **A map** is an object, its keys strings: a number in decimal, an enum by name.

## Bounds (decided by Brian, 24 Nov 2026)

| Bound | Word | Meaning |
|---|---|---|
| lower, inclusive | `.atLeast(n)` | n or more |
| upper, inclusive | `.atMost(n)` | n or less |
| lower, exclusive | `.greaterThan(n)` | more than n |
| upper, exclusive | `.lessThan(n)` | less than n |
| size | `.ofSize(atLeast(1), atMost(50))`, `.ofSize(atMost(50))`, `.ofSize(n)` exact, `.nonEmpty()` | the same bound words, as arguments, each a `Bound` |
| string length | `.ofLength(…)` | same pattern as size |
| average size | `.averageSize(n)`, `.averageLength(n)` for a string | the average within the bounds; without it, the minimum and about 7 more |
| string alphabet | `strings().from("ACGT")`, `strings().from(LETTERS, DIGITS)` | its characters only, each as likely, the first the simplest; a character given twice is drawn twice as often; several alphabets one after another. Named alphabets, all ASCII, each in strings' order (decision 96): `DIGITS`, `HEX_DIGITS`, `LOWERCASE`, `UPPERCASE`, `LETTERS`, `ALPHANUMERIC`, `PRINTABLE_ASCII`, `WHITESPACE`; Rust `alphabets::LOWERCASE`, Swift `.lowercase` (E27). An alphabet turns off the awkward characters `strings()` leans to |
| not blank | `strings().nonBlank()` | at least one character that isn't whitespace (Unicode's White_Space and U+001C to U+001F), built so, never filtered: a string drawn all whitespace has one place drawn again; shrinks to `a` (decision 96) |
| one line | `strings().singleLine()` | no line breaks (LF, VT, FF, CR, NEL, U+2028, U+2029), left out by index, never filtered; the other awkward characters stay (decision 96) |
| lone surrogates, Java | `strings().loneSurrogates()` | half a surrogate pair alone may be drawn: the surrogates last in strings' order, U+D800, U+DBFF, U+DC00 and U+DFFF among the edges; without it, never (decision 163) |
| strings a regex matches | `strings().matching("[A-Z]{3}-\\d{4}")` | in full, in the language's own regex syntax (decision 42); each alternative as likely, a repeat its least and about 7 more, each character as likely as another in its class, simplest first; takes no bounds or alphabet |

- **Not in 1.0:** `between`, `above`/`below`, `ofSizeAtMost`, `min`/`max` as builders.
- **Range sugar:** range literals are accepted wherever a domain or a size goes, with their own language's meaning: Rust `1..=100` (closed) and `0..n` (half-open); Swift `1...100` and `0..<n`. Docs show the words first.
- **Java helpers:** the static `atLeast`/`atMost`/`greaterThan`/`lessThan` helpers for sizes live in their own small package, `io.proptastic.bounds` (`Bounds`), so a static star import reads well: `import static io.proptastic.bounds.Bounds.*;` (Brian, 26 Nov). Mockito's static `atLeast`/`atMost` clash with a star import of both, which is accepted.
- **Rust:** `of_size((at_least(1), at_most(50)))` (one tuple, as with several draws), `of_size(at_most(50))`, or `of_size(1..=50)`.
- **Swift:** `.ofSize(atLeast: 1, atMost: 50)`, labelled with the same words, or `.ofSize(1...50)`.

## Dates, times and other values (decided by Brian, 3 Dec 2026)

Docs: [Dates](https://docs.proptastic.io/guides/dates/) and [Domains](https://docs.proptastic.io/reference/domains/). "From one date to another, except weekends" is two refinements on one core domain, not a plugin. Every word draws the language's own type (the contract's E24), and each is in the contract's `words` as `planned` until the edition builds it (decision 78).

```java
forAll(dates().atLeast(LocalDate.of(2026, 1, 1)).atMost(LocalDate.of(2026, 12, 31))
        .excluding(SATURDAY, SUNDAY)
        .excluding(holidays))                    // a Set<LocalDate> the test owns
    .check(trade -> assertTrue(calendar.isBusinessDay(settle(trade, 1))));
```
```rust
for_all(dates::<NaiveDate>().at_least(jan_1).at_most(dec_31)
        .excluding([Weekday::Sat, Weekday::Sun])
        .excluding(&holidays))
    .check(|trade| assert!(calendar.is_business_day(settle(trade, 1))));
```
```swift
forAll(dates().atLeast(jan1).atMost(dec31)
        .excluding(.saturday, .sunday)
        .excluding(holidays))
    .check { trade in #expect(calendar.isBusinessDay(settle(trade, 1))) }
```

| Concept | Word | Draws | Shrinks toward |
|---|---|---|---|
| calendar dates | `dates()` | a date in 1900-01-01 to 2100-12-31, or its bounds; a calendar edge about one try in five | 2001-01-01, or the allowed day nearest it |
| times of day | `times()` | a time, whole seconds mostly, a fraction one try in 8 | 00:00:00 |
| dates with times, no zone | `dateTimes()` | a date as `dates()` draws it, then a time on it | 2001-01-01T00:00 |
| moments | `instants()` | a UTC instant in the same window | 2001-01-01T00:00:00Z |
| lengths of time | `durations()` | signed lengths; edges at 0, a nanosecond, a second, 23 h, a day and 25 h, either way | zero |
| fixed offsets | `offsets()` | whole minutes from -18:00 to +18:00; edges at half and quarter hours and the extremes | UTC |
| leave days out | `.excluding(SATURDAY, SUNDAY)`, `.excluding(dates)`, `.excluding(d -> …)` | the allowed days only, by index, never by filter | the allowed day nearest the anchor |
| only these weekdays | `.on(SATURDAY, SUNDAY)` | dates on the days of the week given | the nearest such day to the anchor |
| a step | `.every(Duration.ofMinutes(15))` | times, date-times or instants on that grid only, from midnight; the step divides a day | the grid point nearest the anchor |
| a zone | `.inZones(offsets())` | the date-time placed in a zone drawn from the domain given | the first zone, then the anchor |
| region zones (module) | `zones()` | a zone from the contract's list, UTC first; in `.inZones(zones())`, its transitions, a second, an hour or a day either side, about one try in five | UTC |
| exact decimals | `decimals()`, `.places(2)` | an unscaled whole number in 64 bits and a scale up to the places (10 unless said) | fewer places, then zero |
| UUIDs | `uuids()` | version 4 and 7, version and variant set by construction; the nil and max UUIDs as edges | `00000000-0000-4000-8000-000000000000` |
| number-like text (provisional) | `numerals()` | a whole number in decimal, a fraction one try in 4; one try in 8 an edge where parsers disagree: `-`, `+`, `.`, `1.`, `.5`, `-0`, `00`, `1e5`, `0x1F`, `0X80000000`, `1L`, `NaN`, `Infinity`, ` 1 `, `1_000`, `١٢٣`, `１`, `²` (decision 154) | `0` |

- **The anchor** is Monday 1 January 2001: it survives `.excluding(SATURDAY, SUNDAY)`, it's ISO week 2001-W01-1, its year is neither leap nor a century, and it's Foundation's reference date. 1 January 2000 is a Saturday in ISO week-year 1999, and 1970 is most code's "unset".
- **The window** is 1 January 1900 to 31 December 2100, 73,414 days: every edition can hold it, and `.exhaustively()` can run it. Any bound the type allows is taken.
- **Edges are rules, not dates** (decision 80): the range's ends, the days around each 29 February and a non-leap century year's end of February, a leap year's 366th day, month ends that `plusMonths` clamps, the ISO week-year seam, quarter ends and the 32-bit seconds' turns; after `.excluding` or `.on`, each month's first and last allowed days, the days either side of a run of left-out days, and the days whose T+1 or T+2 crosses one. An edge is its class, then its member, so a leap-day failure shrinks to 29 February 2000; a failure other days give too leaves the class for the smallest of them.
- **By construction:** `.excluding` and `.on` list the allowed days once and draw one by its index, so nothing is filtered away and no shrink leaves them. A range over 100,000 days is refused, as `.exhaustively()` refuses it.
- **Holidays are the test's own**, a set or a predicate given to `.excluding(…)`: proptastic never bundles a calendar.
- **`excluding`, not `except`** (decision 79, amended): `except` is a Python keyword, so an edition there couldn't write it, and `excluding(SATURDAY, SUNDAY)` reads as it means in every language. `.on` stays: `including` would read as "as well".
- **Spreadsheet serials, the `serials` module** (decision 85): `.inSerials(Serial.EXCEL_1900)` on any `dates()` or `dateTimes()` domain draws each value's serial number, a double, in Excel's 1900 system, its 1904 system (`EXCEL_1904`), or OLE Automation's (`OLE_AUTOMATION`), so the refinements, edges and anchor carry over; it adds the serials no date gives, Excel 1900's 0 and fictitious 60 among them. The type is `Serial`: Java `io.proptastic.serials.Serial`, Rust `Serial::Excel1900` behind a `serials` feature, Swift `.excel1900`. The contract's `calendar.serials` pins golden serials every edition checks.
- **Region zones, the `zones` module** (decision 91): `zones()` draws from `calendar.zones`, UTC first, with summer-time zones, zones not a whole hour from UTC, and zones whose rules changed lately. In `.inZones(zones())`, a zone's transitions are edges, found from its rules: a second, an hour or a day either side of the one nearest the anchor first. A wall time the zone repeats takes the earlier offset, or the later as a choice. Their rules are the runtime's tz database, so a failure that drew one says `tzdb: 2026e`, its counterexample file keeps `tzdb=`, and a replay under another version says so on a `!` line. `offsets()` gives the same values on every machine; `zones()` can't.
- **Identifiers with a check, the `identifiers` module** (decision 98): `luhnNumbers()`, `ibans()`, `isins()` and `isbns()` draw a body by construction and then its check digits, so every value and every shrink passes the check; `.mistyped()` changes one character, a digit for a digit or a letter for a letter, so the check catches it. IBANs come from countries whose account numbers carry no check of their own. In the core jar, as `serials` is.
- **Internet values, the `internet` module** (decision 94, provisional): `ipAddresses()`, `domains()`, `emails()` and `urls()`, each drawn by construction in a profile it names. Host names are RFC 1123's under common top-level domains, or the test's own (`domains(elements("test"))`); emails are what RFC 5322's dot-atom and HTML both accept, no quoted local parts or address literals; URLs are absolute `https` and `http` ones a WHATWG parser leaves as they are. `emails(hosts)` and `urls(hosts)` take the hosts. A failure shrinks toward `0.0.0.0`, `a.com`, `a@a.com` and `https://a.com/`. Java: the jar `io.proptastic:proptastic-internet`, `io.proptastic.internet.Internet`. A host name word named `domains()` sits beside proptastic's own sense of a domain, a source of values; the provisional status leaves room to rename it.
- **Path text, the `paths` module** (decision 120, provisional): `paths()` draws path text that must be safe on every system, and `paths(PathProfile.POSIX)` or `paths(PathProfile.WINDOWS)` under one system's rules: one to five names joined by the profile's separator, each an ordinary name or, one in four, a hostile one, each a rule: `..`; `.git` in another case; `.git` with a code point HFS+ ignores; `git~1`; a device name, `CON` to `LPT9`, with an extension or without; trailing dots and spaces; an accented letter as NFC or NFD writes it; the other separator inside a name; a name past 255 characters. One try in 8 it draws a path that broke a real tool, `.Git/config` among them (CVE-2014-9390). It draws the language's string, never its path type, which can't hold every hostile name on every system. A failure shrinks toward `a`, and a device with an extension to `CON.a`. The contract's `paths` holds each profile's rules. The type is `PathProfile`: Java `io.proptastic.paths.PathProfile.WINDOWS` in the core jar, Rust `PathProfile::Windows` behind a `paths` feature, Swift `.windows` in `ProptasticPaths` (E32).
- **Rust:** the type by a turbofish, `dates::<jiff::civil::Date>()`, behind a feature named after its crate, `jiff` first, then `time`, never `chrono`, which the advisory database marks unmaintained (decision 134); region zones behind the feature `zones`, from `jiff`'s bundled tz database, whose version the lockfile pins (decision 135); `.excluding` takes values and its three date shapes through the helper trait `IntoExcluding`. Casing as ever: `date_times`, `in_zones`.
- **Swift:** `.excluding(.saturday, .sunday)`; its civil date type is settled before `dates()` binds, as Foundation's `Date` is an instant only. `.inZones(…)` draws a `ZonedDateTime`, a `Date` and its `TimeZone`, shown as Java shows a `ZonedDateTime`.

## Types only some languages have (decided by Brian, 3 Dec 2026)

Docs: [Types only some languages have](https://docs.proptastic.io/guides/language-types/). Each concept is named once; an edition binds it where its language has it natively, and where it doesn't, an `absent` difference says so, with a reason and a `substitute` (decision 86). No edition invents a type its language lacks, and no word is coined for a type only one language has: that edition's `any` draws it.

- **Where a type lives**, the first that fits: a recipe of existing words; by type only, behind one edition's `any`; a row of the contract's `scalars` table under an existing word (`integers::<u64>()`, `integers(UInt64.self)`); a shared word; an edition's own spelling; a module.
- **The scalar table**, `scalars` in the contract: `i8` to `i128`, `u8` to `u128`, the platform's width, `f32`, `f64`, a character, big integers and decimals, each with its simplest value, edges, choices and each edition's type or absence. Java lacks unsigned, 128-bit and platform-width integers (J9, use `bigIntegers()` bounded); Swift lacks big integers (S4, use `integers(Int128.self)`).
- **Wide values** stay in the choice grammar (decision 87): zigzagged as a whole, then written as 64-bit choices, the most significant first, each bounded by the bound's own 64 bits while the ones before equal the bound's. `bigIntegers()` is the `i128` range unless bounded, so Java and Rust draw the same values.
- **New shared words** (decision 88): `floats()` for 32-bit floats; `bytes()` for byte strings, with `.inBase64()` (Java takes an `Encoder` for another alphabet or no padding), `.inHex()` and `.nonCanonical()`, always encoded from the drawn bytes; planned, `bigIntegers()`. No `characters()` word: each edition draws its character type by type (E26). No `results()` word.
- **A field by name** (E25): Java an accessor reference, Rust a derive attribute, Swift a key path. **Rust draws owned values** only (R7).

## Failure output (decided by Brian, 24 Nov 2026)

Docs: [Failure output](https://docs.proptastic.io/reference/failure-output/).

The user's assertion message comes first, untouched but for the blank lines at its ends (AssertJ's starts with a line break). Then a blank line, the header, and right-aligned facts. The counterexample key is always the longest, so its line keeps the two-space indent mutastic parses.

```text
expected: <2> but was: <1>

sortBySetKeepsSize failed after 2 tries (seed 0x1ba2e4772f7cf8cc)
  shrunk counterexample: xs = [0, 0]
                 pin it: .example(List.of(0, 0))
                  rerun: PROPTASTIC_SEED=0x1ba2e4772f7cf8cc ./gradlew test --tests 'SortTest.sortBySetKeepsSize'
```

- **Counterexample** (decision 64, Brian, 2 Dec 2026): any input proptastic found that breaks the property, the one a failure prints, the one a run saves (`counterexamples/`) and its id. A pin is an `example`: an input you chose to keep, which passes once the bug is fixed. *Failure* is what happens to the property: `failed after N tries`, this output, `property-failed`.
- **Header:** `<test> failed after N tries (seed 0x…)`. No glyph or pill inside a host's message, since the host has already marked the failure. Glyphs and pills belong to `proptastic fuzz`.
- **A test's display name** (decision 180, Brian, 16 Dec 2026): where the code gives a test a name to be shown by, JUnit's `@DisplayName`, a TestNG `@Test`'s `description` or Swift Testing's `@Test("…")`, `<test>` is the test's name, then that name in parentheses, quoted and escaped as the language's string literal: `keepsSizeNamed ("sorting keeps every element") failed after 3 tries (seed 0x5eed)`. `explain` and the reports show it the same way, and `--only` and `explain` take it. The random stream, the id and every file stay keyed on the test's own name.
- **Facts, in order:**
  - `shrunk counterexample` (or `counterexample` when shrinking is off, for a pinned example, or flaky);
  - `fails for any`, when a draw didn't matter (decision 60);
  - `pin it`;
  - `failed at` (Rust only);
  - `rerun`, printed only when proptastic knows the host's command, using the environment variable, and the task or command that ran the test, as the edition's `rerun` binding gives it (Java: Gradle's `docsTest`; Maven's Failsafe, `verify -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=…`, so no unit test runs first). With `PROPTASTIC_COMMANDS=proptastic`, which the CLI sets on every build it starts, it's the CLI's line on any host, `proptastic run --only='com.example.SortTest#sortKeepsSize()' --seed=0x…` (decision 63);
  - `saved` (Rust only: a JSON file under `target/proptastic/`).
- **Stacked layout:** when any value spans lines, or the counterexample or pin line passes the width (`COLUMNS`, else 100), every fact goes key-on-one-line, value indented four spaces below (Truth's rule). `rerun`, `saved` and `failed at` don't count toward the width: they're for copying, and a rerun line alone usually passes 100.
- **Breaking a wide value:** stacked, a value still too wide for its line breaks as the language's formatter breaks a call (Java: google-java-format): each argument or element on a line of its own, four spaces further in, the closing bracket after the last; with several draws, each has a line of its own. The pin line breaks the same way and still compiles where it's pasted (golden tests hold both).
- **Type names in source:** a type is named so the pin compiles where the test's names are in scope. Java: a nested record or enum is named from its top-level class, `Trade.Side.BUY`, so it compiles wherever that class is imported; one nested in the test's own class goes by the name the test uses, `Side.BUY`.
- **A rerun selects exactly one test,** as typed: quote it, and anchor a regex filter (Swift: `--filter 'Suite/test\('`). Run the printed command once in each edition's tests.
- **A pin names its values:** with two or more draws, when the edition knows the draws' names (Java: when javac kept them), each value in the pin line follows a block comment naming its draw, so a reader needn't count positions: `.example(/* low */ 1, /* high */ 0L)`. The comment is valid source in each language, so the line still compiles. Without the names, the pin line and the counterexample line show the values alone, as with one draw.
- **A counterexample names its records' components** (Brian, 1 Dec 2026): a counterexample holding a record ends with a comment naming each record type's components, in the order they first appear, at any depth: `order = new Order(0, 1, 1)  // Order(held, quantity, limit)`. The line stays source to paste; the comment says which number is which. Stacked, the comment is a line of its own under the value, four spaces in. It doesn't count toward the width, and a value holding no record (numbers, strings, lists of them) has none. mutastic reads the whole line, comment included, as the input it names.
- **Values for people, values as source:** the counterexample line shows numbers as written (`50`, `-2147483648`, `NaN`) and strings quoted and escaped; the pin line spells them as the language's source does (Java `50L`, `Integer.MIN_VALUE`, `Double.NaN`), so it compiles where it's pasted.
- **A domain can say how to write its values** (decision 95, Brian, 3 Dec 2026: "Yes"): `.writtenAs(form)` gives a type the edition can't write, Joda's `Money` or a class of the test's own, a source form, so the pin line is `.example(Money.parse("USD 0.01"))` rather than the seed, and a record or list holding it pins too. Only the pin line changes; the counterexample line shows the value as before. The form is asked only when a pin is written, and one that throws leaves no source form. A value is followed by what it is, not by equality (Java: identity), so `map` keeps its parts' forms when it returns them and can't know one for a value it makes.
- **Named alphabets, `nonBlank`, `singleLine`** (decision 96, Brian, 3 Dec 2026: "yes please"): `from(…)` takes several alphabets, and the contract's `strings.alphabets` names eight common ASCII ones, each in strings' order so a counterexample shrinks the same way; `nonBlank()` and `singleLine()` are built so, never filtered, as `strings()` draws tabs, spaces and line breaks often. The contract pins the whitespace and line-break sets, so no edition's Unicode tables decide them. Not a method per class and not format names: those are the `internet` module's.
- **Byte strings in hex** (decision 93, Brian, 3 Dec 2026: "can we make the output show hex rather than base 10"): a byte string shows its bytes as two hex digits each, on the counterexample line and the pin line alike, in the source form that compiles where it's pasted: Java `HexFormat.of().parseHex("cafebabe0000")`, Rust `b"\xca\xfe\xba\xbe\x00\x00"`, Swift `[0xCA, 0xFE, 0xBA, 0xBE, 0x00, 0x00] as [UInt8]`. Signed decimal (`new byte[] {-54, -2}`) hid the bytes people read in specs and dumps.
- **Escaping:** every edition escapes control, format and bidi characters itself, in values and pin lines in the language's own escape (U+202E is Java `\u202e`, Rust and Swift `\u{202e}`), and in events in JSON's. A language's default printing isn't trusted. Which characters, as which Unicode assigns them, is the contract's `escaping` (decision 101): Unicode 16.0.0's Cc, Cf, Cs, Co, Cn, Zl and Zp, never the runtime's own tables, so a counterexample prints the same on every JDK and in every edition; events escape the same set.
- **Everyday characters shrink first** (decision 43, Brian, 2 Dec 2026: "definitely prefer simpler characters on a tie"): a counterexample with fewer characters past printable ASCII is simpler, before it has fewer choices, so `length() > 5` shrinks to `"aaaaaa"`, not `"aa𐀀𐀀"`, which Java counts as six too. What a string's length counts is each language's own (E17).
- **Edges shrink to the true minimum** (decision 80, amended, Brian, 3 Dec 2026: "Shrink to the true minimum"): one rule for every domain with edges, its own, a date's calendar edges, `.edges(…)` and a left-out end's neighbour. A counterexample found at an edge shrinks among the edges first, then may leave them for the domain's plain values, and the smallest failing counterexample wins: each is ordered as its domain's plain path draws its value, so an edge is no simpler than the same value drawn plainly, and a plain value that is an edge, a leap day drawn plainly, shrinks among the edges too. A value the plain path can't draw, such as NaN, the nil UUID or Excel 1900's serial 60, stays an edge, and a failure only it causes shrinks to it.
- **Draw spans** (decision 108, Brian, 4 Dec 2026: "Before the contract freezes"): each draw records where it starts and ends in the choice sequence, nested as the draws were, so a shrinker works on a whole element, record or step wherever its choices are: a list's span holds its elements', each from its flag; a record's its fields'; a step's its flag, pick and arguments. The labels and the text of a span tree, `draw[0,5){list[0,5){element[0,2) element[2,4)}}`, are the contract's `counterexamples.spans`, with trees every edition's contract test checks. Spans are worked out again on every replay, so no file, id or event keeps them. A stateful test's two deposits now merge into one though a sealed type's pick sits between the step's flag and its amount.
- **Long lists shrink to the fewest items, in order** (decision 177, Brian, 9 Dec 2026): the same simpler inputs as before, reached within the budget. Items are gathered into one another before the passes that cost runs for each; a list's, map's or stateful test's items are put in order in one run where the order doesn't matter; what's left of a sum goes in the last item it fits, `[500, 1000]`; a size a `flatMap` picked shrinks with its items; and a candidate already run isn't run again.
- **A sparse failure shrinks to the nearest failing input** (decision 182, amends 176): a binary search finds a choice's least failing value only where every value above it fails too. Where only a few fail, a date failing on the month ends `plusMonths` clamps or a year failing every 400th, it stopped at a failing value whose neighbour below passed: 1997-05-31 for 2001-01-29, 2800 for 400. Once a round and lowering two together are stuck, each choice is tried divided by 8 down to 3, the lowest first, then at 1 up to 63, the first that fails kept, before stepping down. What a seed draws is unchanged; the counterexample it shrinks to may not be.
- **A failure under a strict filter shrinks to the least value the filter keeps** (decision 183, amends 176 and 182): a value a filter rejects reads to a shrink as a pass, as the filter draws its next attempt from the choices after the candidate, all 0. Under a filter that keeps few, one in ten, every probe of a binary search lands on a rejected value, so `integers().filter(n -> n % 10 == 0)` failing over 100 stopped at 150 or in the millions where 110 fails. Once a round and lowering two together are stuck, before dividing, each choice a filter's attempt holds is lowered by a binary search whose every candidate draws that attempt again after it, its choice one higher each time, up to 99 times and below the choice's own value. Where the filter kept one of those, the candidate is run again with that value in the lowered one's place. A filter that keeps fewer than one value in a hundred can still stop short. What a seed draws is unchanged; the counterexample it shrinks to may not be.
- **Too rare** (decision 45): a run whose `require` label is surely rarer than asked fails with no counterexample, as there's no input to shrink: `fullBasketsComeUp covered too little in 800 tries (seed 0x5eed)`, then a `too rare:` fact for each such label, `"twenty items or more" in 57 of 800 tries (7.12%), needs 20%`, the `rerun` line, a `!` line saying how to draw it more often, or to check one input of the case every run with `.example(…)` in place of `require` (never a seed, which stops reaching the case once a domain changes), and the `classify` table.
- **Incomplete** (decision 107): a `require` label still unsure at 64 times the tries is never a silent pass. The pass prints `<test> passed, but its coverage is incomplete after 6,400 tries (seed 0x5eed)`, then for each such label an `incomplete:` fact, `"eighteen items or more" in 567 of 6,400 tries (8.86%), needs 10%`, and a `leaning:` fact, which way the tries lean and how sure they got, `too rare, wrong at most 1 time in 2,100; a call needs 1 in 1,000,000,000`, or `neither way yet; …`, the `rerun` line, and `!` lines saying what settles it and that `PROPTASTIC_INCOMPLETE=fail` fails on it. With that setting the property fails instead, its header `<test> failed: its coverage is incomplete after …`, the same facts and the `classify` table.
- **Never came up** (decision 77): a run that follows a model or a spec fails when an outcome or action never came up, or one `.unreachable` named came up, and names the seed it was drawn from beside the count, then the `rerun` line, as every failure does: `spec Reserve's action Expire never came up in 101 runs (seed 0x5eed), so following it said nothing of that step: …`.
- **A cap on a search's kept inputs** (decision 99, Brian, 3 Dec 2026: "yes"): `PROPTASTIC_FUZZ_KEEP`, 1,000 unless said, bounds the inputs `.proptastic/fuzz/<name>/` holds for a property; past it the least useful go first, those a search replayed and didn't keep, then those first to reach the fewest features, the longest first. A count, as the corpus's cap is.
- **Sizes in the statistics** (decision 100, Brian, 3 Dec 2026: "fair, we can show them as stats instead"): under the `classify` table, a `sizes` table gives each sized draw's, and each kind of sized value inside it, 50th, 90th and 99th percentile sizes, and the events' `sizes` the same; printed where the `classify` table is, and on a pass with `PROPTASTIC_STATISTICS` on. Statistics only: `averageSize` and the size bounds stay the only knobs.
- **Which values mattered** (decision 60): after shrinking, each draw is drawn afresh 20 times, or as many as `PROPTASTIC_REDRAWS` says (decision 89; `0` turns it off), the others held as shrinking left them; one that still fails the same way every time didn't matter, and a `fails for any:` fact after the counterexample names it: `fails for any: bobHas`. A try rejected isn't counted, and fewer than half counted (10 of 20) say nothing. Not for steps, nor when shrinking is off or found nothing smaller.
- **Flaky:** a failing input is replayed once before shrinking. If it passes, the report says `counterexample:` with a `! flaky:` line and doesn't shrink. The header says which: `<test> failed on try N, then passed when that input ran again (seed 0x…)`, or, for the saved counterexample, `<test> failed on its saved counterexample, then passed when it ran again (seed 0x…)` (decision 118). Whether a smaller input fails the same way is each edition's (E29).
- **Rust:** a failing pinned example also prints `failed at` and `saved`.
- **Mutant runs:** mutastic passes `0x`-hex seeds and `PROPTASTIC_EVENTS=false`, so a mutant's run doesn't overwrite the person's event files.
- **Java:** `PropertyFailure extends org.opentest4j.AssertionFailedError`. Message = original + blank line + report; expected/actual copied from the original; cause = the original; the stack trace copied from the original.
- **Colour** (decision 22, amended 1 Dec 2026, proposed): `PROPTASTIC_COLOR`, `auto` by default,
  or `always` / `never`. `auto` colours only where colour is rendered and kept out of files: the
  test's own terminal, the IDE's own test runner, or anywhere `FORCE_COLOR` is set; never with
  `NO_COLOR` or `TERM=dumb`, nor for an agent or mutastic. A build tool that writes a test's output
  into reports (Java: Gradle and Maven) stays plain unless asked. Colour is only added, so stripping it gives
  the plain text exactly, and the palette is mutastic's: red only on `failed` and its kin, bold
  input and names, cyan for what to copy, dim labels, green `followed`, amber `!`. No glyph or
  pill inside a host's message.
- **`classify`:** prints on failure and on request, never on a pass. A missed coverage target prints one `!` warning.
- **Later, behind a verbose setting:** values printed beside source lines, Hedgehog-style.
- **Fuzz runner exits:** 130 on Ctrl-C, 0 when the budget is reached with nothing found, 1 on a counterexample.
- **Seeds:** a bare number such as `12345` is refused, with a message saying seeds are `0x` and hex digits.
- **Stateful tests** (Brian, 30 Nov 2026): a broken invariant leads, `invariant "no balance goes below zero" broke after step 3: withdraw("alice", 1)` (or `broke at the start`); a step's own failure leads with its message, `step 3 failed: withdraw("alice", 1)` under it (`threw` where the edition can tell a step's own failure from a failed assertion: Java any `Throwable` but an `AssertionError`). The counterexample is `shrunk steps:`, stacked, one numbered step a line, the steps taken only, a step that kept a value as making it, `var account1 = open()`, and a later step naming it, `deposit(account1, 5)` (decision 105); after the last, `← ` and the state's text, only when the steps have one (Java: a `toString` the state's type defines). `pin it:` replays them: `.example(step("deposit", "alice", 1L), …)`, or the records for record steps, or, for generated steps, the calls the step builder generated, read as the steps are, `.example(open(), deposit(account(1), 1L))` (decision 105). A pin by name carries a dim note, `// typed pins come from @StepBuilder`, the edition's own step builder named; a pin that calls a step builder's methods notes their import instead, `// import static bank.BankingStep.*`. The bug is keyed on the invariant's name, so shrinking never trades one broken invariant for another. mutastic's parser doesn't read `shrunk steps:` yet: until its contract PR, it names no input for a stateful failure.
- **Steps on threads** (decision 39, names confirmed by Brian, 2 Dec 2026): the failure leads with what went wrong: `deadlock: thread 1 holds "London", waits for "NewYork"; thread 2 holds "NewYork", waits for "London"`, `invariant "…" broke after the threads' steps`, a step's own message then `step 1 of thread 2 failed: withdraw(60)`, or `no order of the threads' steps, one at a time, gives what they saw` with what each thread saw (`they saw:  thread 1: withdraw(1) → true`, a line a thread), each order tried one at a time and where it stopped fitting (`one at a time:  withdraw(100) → true, then withdraw(1) → false`, a line an order; past four, the four that got furthest and `N more orders tried, none further`), and which step began before another and ended after it (`thread 1's withdraw(1) → true began before thread 2's withdraw(100) and ended after it`; decision 111). `shrunk steps:` is the interleaving, after `first` and the steps taken before the threads, numbered, when there are any (decision 109): a column per thread headed `thread 1`, its steps numbered, time going down, under each step `locks`, `unlocks` and `waits for` with the lock's name, a lock taken and let go with nothing between on one line, `locks and unlocks "account"`, the name given only the first time in a column when the schedule has one lock, and `→ answer` when it returned. `pin it:` is a `first(…)` when there are steps before the threads, then a `thread(…)` per thread, each step pinned as on one thread (`withdraw(60L)` for generated steps). The order one at a time must leave a state equal to the threads' by the edition's equality for states (Java: the text of a `toString` the state's type defines); a step's ending is `threw` only where the edition can tell it from a failed assertion. The same seed prints the same report, byte for byte.
- **A pass on threads** (decision 40, agreed by Brian, 2 Dec 2026): it says what it searched, and claims no more. `passed on 2 threads, 100 runs (every schedule with up to 2 preemptions: 4,812) · no deadlock · held "never overdrawn" · each fits an order of its steps, one at a time`, then the `how sure:` line over the random runs: `0 of 100 runs failed, so under 3% of runs drawn this way fail it (95% confidence)`. The schedules aren't drawn at random, so the bound is over runs, never schedules. A run that reached the cap on schedules claims only the bounds it searched in full: `every schedule with up to 2 preemptions on 97 runs, up to 1 on 3 runs`, or `the first 1,000 schedules` where it finished none.
- **Following a model** (decision 37): a failure leads with the verdict and the model's version,
  `does not follow model Trading.reserve 0.1.0 (Lean)` or `does not follow spec Reserve
  sha256:a125e337 (TLA+)`, then the line that says where. A pass names the same, then how sure it
  is of what was drawn, under the outcome or action counts:

  ```text
  followed model Trading.reserve 0.1.0 on 100 tries (Lean; proved …) · outcomes fits 42 · …
    how sure: 0 of 100 tries failed, so under 3% of inputs drawn this way fail it (95% confidence)
  ```

  The version is the model's own (a protocol `"version"`, a Lake package's `version`, a spec's
  `\* version:` comment), else `sha256:` and 8 hex digits of its sources. The bound is the exact
  `1 - 0.05^(1/n)` over the random tries passed (about 3/n, the rule of three), rounded up; it's
  about the domains' distribution only, so it always says "drawn this way".
- **A step a spec doesn't allow** (decision 34, 2 Dec 2026): under `allowed` and `did`, the failure says what the step did to the spec's rules. `differs reserved 15 → 30 · status[B] rejected → approved` names each variable that differs from the nearest state the spec allowed, down to the value (`changed`, from the state before, where the spec allows no such step); colour makes each variable amber. Then, where the spec's config names INVARIANTs, which the code's state breaks and keeps: `breaks  invariant Within: position <= Limit, with position = 110, Limit = 100`, `keeps   invariants Accounted`, `breaks` red and `keeps` green. TLC evaluates them, run with the code's state as its only initial state and the config's constants, so any spec works and only what its config declares is used. It needs `PROPTASTIC_TLC`, the path to `tla2tools.jar`; without it, `invariants Within, Accounted not checked: set PROPTASTIC_TLC to TLC's tla2tools.jar`. It runs once, for the failure shown, and never in a mutant's run.
- **Where the line is explained** (decision 41, 2 Dec 2026): the first `how sure:` line a run
  prints is followed by where it's explained, its label right-aligned under `how sure:`, and
  later lines in the run go without it:

  ```text
    how sure: 0 of 100 tries failed, so under 3% of inputs drawn this way fail it (95% confidence)
         why: https://docs.proptastic.io/concepts/how-sure-is-a-pass/
  ```

  The address is the docs' guide "How sure is a pass?".
  `PROPTASTIC_EXPLAIN=1` adds the long form under every `how sure:` line, before the pointer:
  `the tries:` (or `the runs:`) what was counted and what wasn't, `the schedules:` on threads,
  `the bound:` how it's worked out (`1 - 0.05^(1/n)`, about 3/n, the rule of three), `drawn this
  way:` and `edge cases:` what it covers and doesn't, and `shrinking:`, which has no part in a
  pass. Each fact is four spaces in, wrapped at 80 columns.
- **mutastic:** its parser reads the stacked form, and mutastic-rs reads proptastic's lines. That's one contract PR, then its Rust PR.

## Run-time manifest

No host can tell a property from a plain test by looking at it, so each `check` records its own as it starts, in `properties.json` beside the counterexamples and events (Java: `build/proptastic`, or `target/proptastic` under Maven). One JSON line per property, in order of its id, each run replacing the line it had: `id`, `class`, `method`, `signature`, `key`, `domains`, `seed`, `seeded` (`chain`, `setting` or `random`), `tries`, `budget`, `profile`, and `at`, where `forAll(…)` was called, its `path` and `line` (Java: `com/example/SortTest.java`, from the stack), which the CLI's `--at` selects by and `example` pins after; `task`, the host's task that ran it, as the CLI runs it again (Java: a Gradle test task's name, `test` or `docsTest`; Maven's `test` under Surefire, `verify` under Failsafe); and `displayName`, the name the test's framework shows, where the code gives one, else `null` (decision 180). It's for mutastic and the CLI to read. Its schema is `contract/schemas/manifest/v1.json`, and the events' is `contract/schemas/events/v1.json`; the contract's `schemas` pins each by its SHA-256, and Java's tests hold what the library writes to them. A mutant's run (`PROPTASTIC_EVENTS=false`) writes none.

## Settings

Every setting is an environment variable, `PROPTASTIC_` and its name in capitals: `PROPTASTIC_SEED`, `PROPTASTIC_TRIES`, `PROPTASTIC_EVENTS`. It's the same name in every edition, and the contract's `settings` lists each with what it takes and its default. A blank one counts as not set. Java also reads each as a system property, the variable in lower case with dots for underscores (`proptastic.tries`), which wins over the variable; no other edition has system properties.

## Contract rules (decided 24 Nov 2026)

- **Failure wording:**
  - with shrinking off: `counterexample:` (no "shrunk");
  - when a pinned example fails: `<test> failed on example N of M (via "…")`, then `counterexample: …`, with no pin line;
  - when a value has no source form: `pin it: .seed(0x…)  // no source form for this input`.
- **A word's status** (decisions 78 and 83): with none, a word is settled. `planned` is decided and in no edition yet. `provisional` may change in a minor release without a deprecation, and is printed so beside the word on the vocabulary page and in the domains catalogue; it leaves the status only once every edition binds it.
- **Counts:** "1 try" / "N tries", grouped with English commas from 1,000 and shares written with a point, whatever the machine's locale (decision 72).
- **Seed:** `.seed(n)` in code beats the environment (`PROPTASTIC_SEED`). Seeds print and parse as `0x` hex.
- **Random stream:** keyed on the test's signature or name only, never its class, so mutastic's renamed test copies draw the same inputs.
- **How far each edition is** (decision 112): an edition with bindings keeps an `adoption` beside them, an entry for each difference it binds or that names it and for each conformance scenario, `implemented` with the merged pull requests or the release behind it, or `pending` with its cards and target release. An entry turns `implemented` in the pull request that makes it true. No edition releases X.Y.Z with an entry pending for X.Y.Z or earlier: `node scripts/contract.mjs release <edition> X.Y.Z` says what stops it, and `just contract` checks every edition's entries.
- **Conformance scenarios** (decision 113): properties written in words, each with the report every edition prints for it once masked (the test's name, tries and seed, a draw's name, the pin line's literals, and the `rerun`, `failed at` and `saved` facts). Each edition writes each scenario as a test in its own language, Java's in `ConformanceTest`, and compares what's left line for line.
- **Docs parity** (decision 184): the contract's `docs` section lists what every kept edition's docs owe, D1 to D8: the repository's files, the README's and CONTRIBUTING's headings, README code a test runs, the latest release's changelog on main, doc comments failed by a lint, an API reference published for every release, and a site whose parts one edition lacks name why. Each edition's adoption has an entry for each, as for a difference, and its `docs` block says what the checks read. `scripts/docs-check.mjs`, pinned beside the contract in each edition, checks D1 to D6 in its CI, failing on one the adoption says is implemented; a release runs `check-editions --release --edition <id>` too.

## The CLI (decided by Brian, 2 Dec 2026)

A property already runs in the build's own tests. The CLI does the jobs a test run can't do on its own: it makes the settings asked for reach the tests, searches for as long as it's given, and pins a counterexample in the code when a person says so. One binary, `proptastic`, serves every edition and ships with Java's 1.0. The contract's `commands`, `options`, `environment`, `exitCodes`, `errors`, `help` and `stores` hold it, and decisions 48 to 59 its rules.

- **Commands:** a command has an exit meaning of its own (decision 48); a variant of its job is an option.
  - `proptastic run`: the properties through the host's own test runner (decision 50), with `--profile`, `--seed`, `--tries`, `--only`, `--at`, `--replay` (no new tries: `PROPTASTIC_TRIES=0`, decision 53), `--no-shrink`, `--statistics` and `--report`, proptastic's own report of the run in `json`, `html` or `sarif`, apart from the build's test report (decision 76). Each option that is a setting sets its variable on the host's run; the build's own setting still wins, and the CLI says so (decision 49).
  - `proptastic fuzz`: a search for `--for` a while, the corpus first: coverage-guided when its worker runs, counting branches reached over branches loaded in `--cover`'s packages, with `--workers` searching at once; else rounds of the host, and it says which and why (decision 56). With `--seed`, `--tries`, `--only`, `--at`, `--progress` and `--report`: every search's seed is drawn from `--seed`, or from one fuzz draws and prints, so a search repeats under the same build, fuzz area, `--workers` and `--tries`, and `--tries` without `--for` searches each property once (decision 169). It exits 0 when the time runs out with nothing found, 3 when an input hangs, and 130 on Ctrl-C.
  - `proptastic explain`: everything known of a property, or of one of its outcomes, from the last run; bare, every property (decision 57). It exits 0 whatever it finds.
  - `proptastic example`: pins a counterexample as `.example(…).via("proptastic: c4f1a2b9e")` (decision 54); `--propose` with `--reason` records it for a person to `--accept`, `--remove` takes one back, `--prune` drops what no longer holds. With `CI` set it doesn't pin or accept (decision 55).
  - `proptastic corpus`: the inputs kept for each property, never called coverage; `--merge` copies another corpus in, `--prune` keeps a minimal cover, the fewest entries, found exactly (decisions 58 and 173).
  - Every command takes `--format`, `--color`, `--edition` and `--host`. `--host` chooses the host where the CLI would choose another: `--host=cargo` where nextest is installed, so a Rust project's doctests run, `--host=maven` beside a Gradle build, whose files `explain`, `example` and `corpus` then read (decision 132), or `--host=xcode` where a Swift package has an Xcode project beside it, which runs on `--host=swiftpm` unless told.
- **Names from the outermost class** (decision 180, Brian, 16 Dec 2026): an event's `property`, a report's `name` and the commands name a property after its test's class, suite or module from the outermost, its package or module left out: `NestedTest$Inner$Deeper#keepsSizeDeep`, so two classes `WhenDup` in different outer classes don't share one; a top-level class's is `SortTest#sortKeepsSize`, as before. `--only` and `explain` take that, the innermost class's alone (`Deeper#keepsSizeDeep`), the method's and the display name, each when one property has it, beside the exact id. Each edition's form is its `testNames` binding (E36).
- **Counterexample ids:** `c`, for counterexample, and 8 hex digits, from the property's id and its choices (decision 52). The counterexample file holds it as `id=`, before the seed, and the `property-failed` event as `id`. An id is made once, when the counterexample is first saved, and kept: a replay that finds it again, a renamed test whose file moved with it, or a later form of the choices' text never changes it, as proposals, pins and commands name it (decision 67). The choices' text is pinned in the contract's `counterexamples`, a grammar with examples, beside golden ids every edition's contract test checks.
- **What a run leaves for the CLI** (decision 61): each event is stamped with `run`, the test process's 16 hex digits, and `started`, when its property started, so `run` tells its own run's events without trusting a file's time. A pass's event carries `howSure`, the numbers its `how sure:` line is worked from, and one that followed a model or a spec carries `model` and `outcomes`, each of a model's outcomes with the `smallest` input that reached it, so `explain` works from the event alone.
- **Where things are kept** (decision 51): the manifest, events and counterexamples (`counterexamples/<name>.txt` and `events/<name>.json`, <name> the property's id made safe on every system with a hash of it after, decision 90) in the build directory, disposable; `.proptastic/proposals.yaml` committed, in mutastic's shape, as `proptastic.proposals/v1` describes it (decision 68); `.proptastic/corpus/<name>/` and `.proptastic/fuzz/<name>/` disposable, named by the same rule, from the corpus key and the id. No file or folder is named after a property by any other rule. The first time anything makes `.proptastic/`, it writes `.proptastic/.gitignore` there, listing `fuzz/`, with the contract's text; one already there is never touched, and a folder that already exists gets none (decision 97).
- **Exit codes:** 0 passed or done, 1 a counterexample or a refusal that did nothing, 2 a mistake in the command, a file or the environment, 3 the build or a test that isn't a property failed before any property ran, 4 proptastic went wrong, 130 fuzz stopped with Ctrl-C.
- **Help and errors** are mutastic's (decision 59): one close name, the line to run, and the code only in a `run-failed` event.
- **Build plugins** (decision 102, Brian, 4 Dec 2026): a Java project runs the five commands from its own build with no native CLI, the Gradle plugin's tasks `proptasticRun` to `proptasticCorpus` with `-Pproptastic.<option>`, the Maven plugin's goals `proptastic:run` to `proptastic:corpus` with `-Dproptastic.<option>`, each option named in camel case (`noShrink`). Both run the commands in Java, held to the contract as the CLI is: the same options but `--edition` and `--host`, the same exits, and the same output for the same files, each command they offer written the build's way. The `proptastic { }` extension and the Maven plugin's `<configuration>` take each setting by its name in camel case and set its variable on the test tasks; a `-P` or `-D` property beats the build file. A plugin sets `PROPTASTIC_COMMANDS` to its own command, so a failure's `rerun:` line is `./gradlew proptasticRun -Pproptastic.only='…' -Pproptastic.seed=0x…`, and an interrupted build stops as the build tool stops it, the plugin printing what the CLI prints when stopped.

## Allowed differences

Some rules every edition keeps in its own form: how a test is named, the rerun line, where files go, colour, literals, escapes, draw names, the state's text and equality, `threw`, the step builder, sharing a state across threads, the lock, which types a model's JSON writes as what, regex syntax, what a string's length counts, how TLC is run, and for the CLI the hosts it drives, how it pins an example and how fuzz searches, how code under test gets switch points, and which test checks the golden counterexample ids, and which types the date, time, decimal and UUID words draw, how `with` names a field, what one character is, how alphabets are named, which types the floating-point and collection words draw and what a drawn value must be, when a smaller input fails the same way, which values compare with which TLA+ values, how a project builds its models, where the `paths` module lives, how a law's near draw nudges choices and which types have neighbours, how a property whose model can't start is reported skipped, how a property is named from its outermost class and which display names it shows, which builds and test runners run its properties, which generator turns a seed into choices (decision 136), and which of proptastic's settings its mutastic sets for a mutant's run. Each is an `each` difference in the contract (E1–E39), and each edition's form is its binding, in the contract's `editions`: Java's and Rust's are kept, Swift's is pending. The differences below are the rest.

- Java `longs()`: Java has no generic numeric `integers<T>`. (`doubles()` is shared.)
- Java, in Kotlin: `.with(Line::quantity, d)` from the `proptastic-kotlin` jar, an extension taking Kotlin's `KProperty1`, names a data class's property (decision 44). The same word as the library's `.with`, whose `Line::quantity` is a record's accessor: a Kotlin property reference reaches Java as a lambda that hides its name, so Kotlin names it itself.
- Java `Points`' calls, for the agent's rewritten code (J5, decision 65): `point`, `monitorEnter`, `monitorExit`, `lock`, `lockInterruptibly`, `tryLock`, `unlock`, `newCondition`, `await`, `awaitUninterruptibly`, `signal`, `signalAll`, `waitOn`, `notifyOn`, `notifyAllOn`, `unswitched`, `park`, `parkNanos`, `parkUntil`, `unpark`, `put`, `take`, `offer`, `poll`, `writeLock`, `writeLockInterruptibly`, `readLock`, `readLockInterruptibly`, `tryWriteLock` and `tryReadLock`, each named for the call it stands in for; a monitor's `wait` and `notify` are `Object`'s own, final, so theirs end in `On`; `unswitched` goes before a call no point can be put inside (a hidden class defined, a field handle made, a field reached by reflection), which the next pass of steps on threads says once. A person never writes them.
- Java `Probes.hit(id)`, for code the agent rewrites for coverage (J6, decision 66): each probe's call. A person never writes it.
- Java `Fuzzing`'s `arm`, `stop`, `result`, `disarm` and `running`, for fuzz's worker (J7, decision 69): it arms a coverage-guided search for a property, which that property's `check` runs in place of its random tries. A person never calls them.
- Java `Compares`' `icmp`, `lcmp` and `equals`, and `icmpConstant` and `lcmpConstant` for a comparison with a constant, for code the agent rewrites for coverage (J8, decision 71): each stands in for a comparison, and while a search runs keeps what it compared with for it to try, a constant alone. A person never calls them.
- Java `java(TheModel.class)`, and `Model.serve`, `outcome` and `answer`, for a model written in Java (J10, decision 104): the model's `main` calls `Model.serve("LeapYear", List.of(outcome("leap", "…"), …), values -> answer("leap", true))`, which says its first line and answers each try, a function that throws said as the model's error; `java(…)` runs that class with the tests' own Java and class path. A model in another language is that language's program, run by `command(…)`.
- Java `strings().loneSurrogates()` (J11, decision 163): a Java `String` can hold half a surrogate pair alone, so Java draws one when asked; Rust's and Swift's strings can't, and their decoders are tested with `bytes()`' `ED A0 80`.
- Java `.ambient()` (J12, decision 162): Java formats and parses with the JVM's default locale and zone, so each try can run under a drawn pair; Rust and Swift format the same everywhere, and a process's `TZ` can't safely change under running threads.
- Java's strings lean to whole strings whose `hashCode` breaks code (J13, decision 159): `polygenelubricants`, `f5a5a608`, `Aa` and `BB`. `String.hashCode` is fixed by Java's specification and code does arithmetic on it; Rust's and Swift's string hashes are seeded per process.
- Rust tuples for several draws, several-draw examples, and two size bounds (`of_size((at_least(1), at_most(50)))`): Rust has no variadics or overloads.
- Rust `integers::<i32>()` and `doubles::<f64>()` turbofish: Rust can't default a function's type parameter. `floats()` is `doubles::<f32>()` (R2).
- Rust draws owned values only (R7): `String`, `Vec<u8>`, never `&str`; the check borrows.
- Rust `Integer`, `Float`, `Size` and `proptastic::domains` (R8): the sealed traits `integers::<T>()` and `doubles::<T>()` take, what `of_size` takes (a number, a `Bound`, two as a tuple, a range), and the module of the types the domain functions return.
- Rust `IntoDomain`, `SourceForm`, `IntoExcluding`: helper traits for range/tuple domains, pin lines, and the shapes `.excluding(…)` takes: values, and for dates days of the week, a set or a function.
- Rust tuples and slices where a word takes several of a kind (R9): `step("deposit", ("alice".to_string(), 1_i64))`, `.example([step(…), …])`, `thread([…])` and `first([…])`, `command(["python3", "model.py"])`, `one_of((d1, d2))`, `lean(("models/lean", "banking"))`, `spec(("Reserve", "specs/Reserve.dot"), …)`, a graph at a path of its own, beside `spec("Reserve", …)`, which reads `models/tla/Reserve.dot`: R1's reason.
- Rust `#[step_builder]` and `#[handle("account")]` (R10): attribute macros where Java has the types `StepBuilder` and `Handle`, as a derive can't go on a trait. `BankingStep` is an enum with no variants whose functions each pin a step as a `Step`: `BankingStep::deposit(…)`.
- Rust `.show()` on steps (R11): generic code can't ask whether a state is `Debug`, so the steps opt in to printing it.
- Rust `proptastic::json::set` and `proptastic::Set(…)` (R12): serde writes a set as it writes a list, so a model's set is marked (decision 115).
- Rust `target((score, "label"))` (R16): a labelled score as a tuple, R1's reason.
- Rust `steps_of(start, domain, take)` (R17): steps drawn as an enum's values; no overloads, as `domain_of`; refused by `.follows(spec(…))`, as a spec's actions are steps by name.
- Rust `shared_steps(start)`, a `SharedSteps` (R18): steps over a state threads share take `&S` where `steps(start)`'s take `&mut S`, and one type can't take both.
- Rust `.compared()` on shared steps (R19): generic code can't ask whether a state is `PartialEq`, so the steps opt in to comparing it, as with `.show()`.
- Rust steps on threads take `Clone` arguments (R20): a run plays the same arguments on up to 1,000 schedules, and a pin gives them as values, which can't be drawn again.
- Rust names a stuck thread without stack frames, and says it's left running (R21): Rust can't read another thread's stack or stop it.
- Rust's coverage probes are counter indexes for one build, and their counts wrap at 256 (R22): sanitizer coverage numbers and counts them so, where decision 66 hashes a probe's place and saturates.
- Rust has no `ambient` (R52): std has no locale, and its zone is the process's `TZ`, which `set_var` can't safely change under running threads and jiff reads once; take a `TimeZone` and test over `zones()`.
- Rust has no `lone_surrogates` (R53): a `String` or `char` can't hold a lone surrogate; EC9's invalid UTF-8 from `bytes()`, and an unpaired surrogate in a list of `u16` for `String::from_utf16`, reach the code that decodes them.
- Rust feeds back no string comparisons to a search (R23): `str` and slice equality ends in `memcmp`, which stable Rust can't trace; integer and `match` comparisons are fed back.
- Rust `Source`'s `choice`, `even` and `flag`, `Source::random` and `Source::replay`, and `.choices()` with `Choice` and `Choices` (R24): what a `Domain` written by hand draws, as `Domain` is a trait a crate can implement.
- Rust `Property`, `Run` with `len` and `is_empty`, and `CheckResult` with `failure` (R25): the types a Rust signature names, what `for_all(…)` returns, the steps a stateful try drew, and what a check returns.
- Rust's search keeps only a compared constant in its dictionary (R26): a Rust build traces every integer comparison, and loop counters swamped both sides.
- Rust `.in_base64()` with `.url_safe()` and `.unpadded()` (R27): std has no base64 encoder to pass, as Java passes a `Base64.Encoder`.
- Rust `domains_under(top_level)`, `emails_at(hosts)` and `urls_at(hosts)` (R28): no overloads, as `domain_of`.
- Rust `paths_under(profile)` for `paths(profile)` (R43): no overloads, as `domains_under`.
- Rust `zones::zone(name)` and `zones::zoned(text)` in pins (R44): read the bundled tz database the values came from, where jiff's `TimeZone::get` and `.parse()` read the system's first.
- Rust follows a value `.written_as(…)` draws by its type and its `Debug` (R29), as a moved value has no identity to follow.
- Rust `FromState` and `Kept` (R30): what `from_state(…)` and `handle("account", 1)` return, types a Rust signature names where Java's return an `Argument` or a value.
- Rust's domain, not its drawn type, says how a value is written in a pin line, through the trait `Writes` (R31): the orphan rule keeps another crate's type from being a `SourceForm`, so `.written_as(…)` asks nothing of the type, and a helper that makes such a domain returns `impl Writes<T>`.
- Rust `lock_of(name, value)` (R32): a named lock that guards a value, as a Rust `Mutex<T>` holds its data; `lock(name)` is `lock_of(name, ())`. Java's `ReentrantLock` guards no value.
- Rust `decimals().places(n)` (R33): refuses `n` past 28, as `rust_decimal`'s `Decimal` holds at most 28 places.
- Rust `big_integers()` (R34): behind the feature `num-bigint`, drawing `num_bigint::BigInt`, as std has no big integer.
- Rust `any::<Vec<u8>>()` (R35): a list of `u8`s, as `lists` draws one, not `bytes()`, as stable Rust can't give `Vec<u8>` an `Arbitrary` of its own.
- Rust `.check_async(async |x| …).await` (R36): an async check, beside `.check`; proptastic depends on no runtime, so the runtime that awaits it polls each try (decisions 137 to 140).
- Rust async steps (R37): `async fn` in a `#[step_builder]` trait and `.step_async(…)`, run by `.check_async().await`; the steps' types `Returns` and `Awaits` keep `.check()` from compiling on a run that awaits.
- Rust `.tasks(n)` and `task([…])` (R38): steps on tasks, the async counterpart of `.threads(n)` and `thread([…])`, played by proptastic's own executor; the state needs neither `Send` nor `Sync`. Under `cfg(proptastic)`, shims of `tokio::sync` and `tokio::spawn` give it a point before every operation and the tasks the code spawns (R41); a deadlock among tasks names them, and a pin that can't be replayed says so (R40).
- Rust stuck async tries (R39): an async try or a play of tasks still waiting after 10 seconds of the wall clock is dropped and fails as stuck.
- Rust `proptastic::tokio` (R41), behind the `tokio` feature: shims of `tokio::spawn` and `tokio::sync` (`Mutex`, `RwLock`, `Notify`, `Semaphore`, `mpsc`, `oneshot`, `watch`, with `mpsc::error`), each a point before an operation that may wait, swapped in by `cfg(proptastic)`; tokio's names, as tokio has them: `AcquireError`, `JoinError`, `JoinHandle`, `MappedMutexGuard`, `Notified`, `OwnedMutexGuard`, `OwnedPermit`, `OwnedSemaphorePermit`, `Permit`, `Receiver`, `Ref`, `SemaphorePermit`, `Sender`, `TryAcquireError`, `UnboundedReceiver`, `UnboundedSender`, `WeakSender`, `abort`, `acquire`, `acquire_many`, `changed`, `channel`, `enable`, `into_panic`, `is_cancelled`, `is_finished`, `is_panic`, `notified`, `recv`, `reserve`, `send`, `spawn`, `subscribe`, `try_into_panic`, `unbounded_channel`.
- Rust `proptastic::sync` (R13), Rust's answer to J5: std's `Mutex`, `RwLock`, `Condvar`, `Once`, atomics (`proptastic::sync::atomic`) and `fence`, swapped in for `std::sync` by `cfg(proptastic)`, each a point before what it does, with std's methods: `call_once`, `call_once_force`, `clear_poison`, `compare_exchange`, `compare_exchange_weak`, `fetch_add`, `fetch_and`, `fetch_max`, `fetch_min`, `fetch_nand`, `fetch_not`, `fetch_or`, `fetch_sub`, `fetch_update`, `fetch_xor`, `get_mut`, `into_inner`, `is_completed`, `is_poisoned`, `load`, `new`, `notify_all`, `notify_one`, `read`, `store`, `swap`, `timed_out`, `try_lock`, `try_read`, `try_write`, `wait`, `wait_timeout`, `wait_timeout_while`, `wait_while` and `write`; and std's types beside them, `Arc`, `Weak`, `LockResult`, `PoisonError`, `TryLockError`, `TryLockResult`, `RwLockReadGuard`, `RwLockWriteGuard` and `WaitTimeoutResult`. `Points` stays inside the crate.
- Rust's answer to J6 (R14, pending): the coverage callbacks in `proptastic-probes`, named as the slice that builds them lands.
- ~~Rust's shrink of a sparse failure (R55)~~, retired 17 Dec 2026: the Rust edition's shrinker runs decision 182's two probes and follows the traces they make, as Java's does. The id stays, never reused.
- Rust's shrink under a strict filter (R56, pending): decision 183's pass isn't in the Rust edition's shrinker yet, so a failure under a filter that keeps few values can stop short, as before it; its pull request runs the pass and moves its pin to the traces it makes.
- Rust's answer to J7 (R15): fuzz arms a property in its test binary by `PROPTASTIC_FUZZ`, its manifest id, and `PROPTASTIC_FUZZ_SEED`, stops it with `STOP` on stdin, and reads protocol 1's words from it: `STARTED`, `PROGRESS`, `FOUND`, `SEARCHED`, `ERROR` and `NOT-READY`.
- A Rust property's id names its test binary as nextest does, then a space and the test's path: `bank::transfers a_transfer_keeps_the_total` (E2, decision 116).
- Rust `domain_of` for the combined form: Rust has no overloads, so `domain(|d| …)` keeps the name and the combined form takes a second one (Brian, 24 Nov).
- Swift `into:` before a constructor in `domain(d1, d2, into: Trade.init)`: Swift requires a label on a parameter that follows a parameter pack. The trailing-closure form needs none.
- Swift `try assume(…)`: Swift can only leave a closure by throwing. Write `try #expect(…)` when the checked expression throws (a Swift rule).
- Swift `check` is `async` (S6): `await forAll(…).check { xs in … }` inside an `async` test. proptastic runs each try inside Swift Testing's issue-handling scope, which is `async`, to see what the try recorded and drop it; a synchronous `check` would block a thread of the cooperative pool.
- Swift fails a try that throws or records an issue (S7): a failing `#expect` or `#require`, `Issue.record(…)`, or under XCTest an `XCTAssert…`. Swift Testing's checks record an issue and carry on, so a try that returned can still have failed. The issues of every try but the one reported are dropped; the failure is one issue at the line of `forAll(…)`.
- Swift refuses `#expect` inside `check` under XCTest (S8): the try fails, saying to use an `XCTAssert…` or a throw. Swift Testing's `#expect` in an XCTest method is lost, on Linux and on macOS alike, and the test passes.
- Swift `PropertyTestCase` (S9): the `XCTestCase` subclass a test class inherits to run properties under XCTest, as only the test's own class can override `record(_:)`, through which XCTest counts an assertion's failure. In a class that doesn't inherit it, a try fails only by throwing.
- Swift reports a try that traps (S10): an index out of range, a force unwrap of `nil` or a failed `precondition` ends the test process, with no unwinding to catch it. proptastic says which property crashed, its seed and its rerun line, and the next run of that test, or `proptastic run`, replays the crashing try in child processes, shrinks it there and reports it as any failure. Tests running beside it don't finish, and aren't replayed.
- Swift's `auto` colour (S11): on when `NO_COLOR` is unset and `TERM` is set and isn't `dumb`, as SwiftPM pipes a test's output and sets `NO_COLOR=1` when its own is piped, and `xcodebuild` sets `TERM=dumb`.
- Swift settings under `xcodebuild` (S12): written `TEST_RUNNER_PROPTASTIC_SEED=0x…`, as `xcodebuild` hands a test only the variables with that prefix, without it; a rerun line under `xcodebuild` writes them so.
- Swift async steps (S13): played one job at a time on a task executor of proptastic's own. The steps, their `async let` and task groups' children, and default actors are scheduled; `Task { … }`, `Task.detached`, the main actor and actors with an executor of their own run outside the schedule, as Java's code outside the switch points does, and the pass line says so.
- Swift `@Handle("account", on: "from", "to")` (S14): the mark is on the method and lists the parameters its step draws from the handles, as Swift takes no custom attribute on a protocol requirement's parameter; a method that keeps and draws carries both marks.
- ~~Swift's `explain` of a pass (S15)~~, retired 14 Dec 2026: Swift's pass events carry `howSure`, so `explain` says how sure a Swift pass is in full, as for Java and Rust. The id stays, never reused.
- Swift's `fuzz` on macOS (S16): rounds of `swift test`, saying why. On Linux the CLI starts the package's test binary for one property, its stdin its own for `STOP`; on macOS a test target is a bundle `xctest` loads, which the CLI doesn't start yet.
- Swift's `--at` (S17): a property's place is its `forAll(…)`'s `#fileID`, its module and file name, `LedgerTests/Balances.swift:12`, so a file in a folder below its module's is named by that, not by its path from the package's root.
- Swift's crash in a search is a find (S18, decision 181): a try that traps ends the armed test binary with no `FOUND`, so `fuzz` runs it once more for that test alone, unarmed, and the library replays the try its running file names, `crashed on try <n> of a search (seed 0x…)`, in child processes, shrinks it and saves it. `fuzz` reports it as its find, with a `!` line saying the signal that killed the binary, on which try, and what the runtime said.
- Swift has no `ambient` (S19): Swift has no default locale that formatting reads, so there's none to draw (decision 162); take a `Locale` and a `TimeZone` and test over the ones a property draws.
- Swift has no `loneSurrogates` (S20): a `String` or `Character` can't hold a lone surrogate; EC9's invalid UTF-8 from `bytes()` reaches the code that decodes it (decision 163).
- Swift's `zones()` (S21, pending) and `bytes()`' `inBase64`, `inHex` and `nonCanonical` (S22, pending): not in Swift's 1.2.0, built later under the shared words.
- ~~Swift's settings `PROPTASTIC_LOG`, `PROPTASTIC_CORPUS_MATRIX` and `PROPTASTIC_CORPUS_REKEY` (S23)~~, retired 17 Dec 2026: the Swift edition reads all three, as Java's and Rust's do. The id stays, never reused.
- Swift's `Bound`, `Probes` and `Compares` (S24, pending): internal in Swift's 1.2.0, where `.ofSize(atLeast: 1, atMost: 50)` takes labelled numbers (S3) and a search's coverage is the library's own; public under the contract's names, or registered otherwise, in a later release.
- ~~Swift's shrink of a sparse failure (S25)~~, retired 17 Dec 2026: the Swift edition's shrinker runs decision 182's two probes and follows the traces they make, as Java's and Rust's do. The id stays, never reused.
- ~~Swift's shrink under a strict filter (S26)~~, retired 18 Dec 2026: the Swift edition's shrinker runs decision 183's pass and follows the traces it makes, as Java's does. The id stays, never reused.
