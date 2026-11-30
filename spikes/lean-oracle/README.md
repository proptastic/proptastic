# Spike: the bank checked against a Lean model

A proof in Lean tells you a model is right. It says nothing about the Java you ship. A property
can tie the two together: proptastic draws an input, gives it to both the Java bank and a compiled
Lean model of it, and checks they agree. If they ever differ, proptastic shrinks the input to the
smallest one where they still differ. So the proof covers the model, and the property covers the
distance between the model and the code. This is the pattern AWS uses for Cedar.

The spike does it for the bank from the docs' bank-account page: accounts by name, in cents, and
a transfer that moves money only when the payer has it.

```
spikes/lean-oracle/
  lean/Bank.lean       the model and the theorem (core Lean 4 only, no Mathlib)
  lean/Main.lean       the model as a program: one JSON line in, one out
  java/oracle/         the Java banks, the Lean process, and the property
```

## Run it

You need Lean (`elan`; the toolchain is pinned in `lean/lean-toolchain`, v4.36.0).

```sh
cd spikes/lean-oracle/lean && lake build      # checks the proof, builds the program
./gradlew leanOracle                          # the property, on the docs' bank: passes
./gradlew leanOracleFailing                   # on a bank with a planted bug: fails on purpose
```

The Gradle tasks run `lake build` first. They aren't part of `check`'s tests, because CI doesn't
install Lean; `check` still compiles the Java and holds it to Checkstyle and the formatter.

## The model

```lean
abbrev Balances := List (String × Int)

def balance : Balances → String → Int
  | [], _ => 0
  | (n, cents) :: rest, name => if n = name then cents else balance rest name

def credit : Balances → String → Int → Balances
  | [], name, amount => [(name, amount)]
  | (n, cents) :: rest, name, amount =>
    if n = name then (n, cents + amount) :: rest else (n, cents) :: credit rest name amount

def total : Balances → Int
  | [] => 0
  | (_, cents) :: rest => cents + total rest

def transfer (bs : Balances) (payer payee : String) (amount : Int) : Balances :=
  if balance bs payer ≥ amount then credit (credit bs payer (-amount)) payee amount else bs
```

- **`Balances`** is a list of pairs, a name and its cents. `Int` has no overflow, so the model
  is about money, not about `long`.
- **`balance`, `credit` and `total`** are each defined by cases on the list: the empty list `[]`,
  or a first account `(n, cents)` followed by the `rest`. That shape is what makes the proof a
  simple induction.
- **`credit`** adds to an account, or opens one at the end. That's what Java's
  `Map.merge(name, amount, Long::sum)` does, so the model needs no special case for a payee with
  no account.
- **`transfer`** is the docs' Java, line for line: if the payer has the amount, take it from the
  payer and give it to the payee; otherwise change nothing.

## The theorem

```lean
theorem total_credit (bs : Balances) (name : String) (amount : Int) :
    total (credit bs name amount) = total bs + amount := by
  induction bs with
  | nil => simp [credit, total]
  | cons account rest ih =>
    obtain ⟨n, cents⟩ := account
    by_cases h : n = name
    · simp [credit, total, h]
      omega
    · simp [credit, total, h, ih]
      omega

theorem transfer_keeps_total (bs : Balances) (payer payee : String) (amount : Int) :
    total (transfer bs payer payee amount) = total bs := by
  unfold transfer
  split
  · rw [total_credit, total_credit]
    omega
  · rfl
```

The general list version went through with core tactics, so the model keeps any number of
accounts; no need to fall back to two. The proof is in two steps: first what `credit` does to the
total, then `transfer`, which is two credits.

- **`induction bs with`** proves it for the empty list (`nil`), then for a list with a first
  account (`cons`), assuming it holds for the `rest`. That assumption is named `ih`.
- **`simp [credit, total]`** rewrites with the definitions named: it unfolds `credit` and `total`
  one step and tidies the result. In the `nil` case, crediting the empty list gives
  `[(name, amount)]`, whose total is `amount + 0`, and `simp` closes the goal on its own.
- **`obtain ⟨n, cents⟩ := account`** splits the first account into its name and its cents, so
  `simp` can match `credit`'s `(n, cents) :: rest` case.
- **`by_cases h : n = name`** splits the proof in two: the first account is the one credited, or
  it isn't. `h` holds the answer, and `simp [..., h]` uses it to pick `credit`'s branch.
- **`omega`** finishes linear arithmetic over integers: here, that
  `cents + amount + total rest = cents + total rest + amount`.
- **`unfold transfer`** replaces `transfer` with its body, the `if`.
- **`split`** splits on that `if`: one goal where the payer has the money, one where they don't.
- **`rw [total_credit, total_credit]`** rewrites with the lemma just proved, once per credit,
  leaving `total bs + -amount + amount = total bs`, which `omega` closes.
- **`rfl`** closes the other branch: nothing changed, so both sides are the same.

`lake build` checks both proofs. There's no `sorry`, and `#print axioms transfer_keeps_total`
shows only Lean's standard `propext` and `Quot.sound`.

## The program

`lean/Main.lean` reads one JSON line per transfer and writes one line back, using core Lean's
`Lean.Json`, so no hand-written format:

```
{"balances":{"alice":50,"bob":0},"from":"alice","to":"bob","amount":50}
{"alice":0,"bob":50}
```

It reads lines until stdin closes, so one process answers every try. A line it can't read gets
`{"error":"…"}`, which the Java side turns into an exception. A JSON object has no order, and Lean
keeps one sorted by name, so the Java side compares balances by name too.

## The property

```java
static void agreesWithTheModel(Supplier<Ledger> banks) {
  forAll(accounts(), people(), people(), amounts())
      .check(
          (accounts, from, to, amount) -> {
            var bank = banks.get();
            accounts.forEach(bank::open);

            bank.transfer(from, to, amount);
            var theModelSays = model.transfer(accounts, from, to, amount);

            assertEquals(theModelSays, new TreeMap<>(bank.balances()));
          });
}

static Domain<Map<String, Long>> accounts() {
  return maps(people(), balances()).ofSize(atMost(3));
}

static Domain<String> people() {
  return elements("alice", "bob", "carol");
}
```

Up to three accounts from three people, so some transfers name someone with no account, and some
have people paying themselves. Balances and amounts are the docs' (0 to 1,000,000, and 1 to
1,000,000). `model` is a `LeanModel`, started once in `@BeforeAll` and stopped in `@AfterAll`.

On the docs' bank it passes:

```
BankAgreesWithTheModelTest STANDARD_ERROR
    the Lean model started in 307 ms

BankAgreesWithTheModelTest > theBankAgreesWithTheModel() PASSED

BankAgreesWithTheModelTest STANDARD_ERROR
    the Lean model answered 101 transfers, 1295 µs each
```

## The planted bug

`BankThatPaysItself` reads both balances before writing either:

```java
public void transfer(String from, String to, long amount) {
  long payerHas = balance(from);
  long payeeHas = balance(to);
  if (payerHas >= amount) {
    balances.put(from, payerHas - amount);
    balances.put(to, payeeHas + amount);
  }
}
```

When someone pays themselves, the second write wins, and the amount is made out of nothing. The
property finds it in a few tries and shrinks it to one cent:

```
BankAgreesWithTheModelTest > theBankThatPaysItselfAgreesWithTheModel() FAILED
    io.proptastic.core.PropertyFailure: expected: <{alice=1}> but was: <{alice=2}>

    theBankThatPaysItselfAgreesWithTheModel failed after 11 tries (seed 0x33051e52ea844137)
      shrunk counterexample: accounts = {"alice"=1L}, from = "alice", to = "alice", amount = 1L
                     pin it: .example(Map.of("alice", 1L), "alice", "alice", 1L)
                      rerun: PROPTASTIC_SEED=0x33051e52ea844137 ./gradlew test --tests 'BankAgreesWithTheModelTest.theBankThatPaysItselfAgreesWithTheModel'
```

alice has one cent and sends it to herself; the model says she still has one, the bank says two.
`expected` is the model and `but was` the bank. (`PROPTASTIC_SEED=0x33051e52ea844137 ./gradlew
leanOracleFailing` reproduces it; the `rerun:` line names `test`, which doesn't run this source
set.)

Shrinking doesn't always get that far. In two of four unseeded runs it stopped with accounts that
play no part, for example:

```
      shrunk counterexample:
        accounts = {"bob"=0L, "carol"=0L, "alice"=1L}, from = "alice", to = "alice", amount = 1L
```

## How long it takes

On a loaded M2 (two other Java builds running):

| What | Time |
|---|---|
| `lake build`, from clean | about 5 s (the proofs under 1 s; most of it is linking a 106 MB program) |
| The Lean process on its own: start, one answer, exit | about 25 ms |
| The model per transfer, inside the process (100,000 lines piped in) | about 3 µs |
| Start in `@BeforeAll`, to the first answer, from the JVM | 260 to 500 ms (mostly Jackson and the JVM warming up) |
| One round trip from the property, steady state (10,000 tries) | about 50 µs |
| One round trip, 100 tries (the default; the JVM is still cold) | 0.8 to 2 ms |
| A whole `./gradlew leanOracle` run, 100 or 10,000 tries | 1.5 to 3 s |

So the process start is paid once, and a try costs tens of microseconds: the pipe and the JSON,
not Lean.

## To make it a proptastic feature

- **An oracle API.** Something like `Oracle.start(path)` returning a typed handle, and a way to
  say "the code agrees with the model" without the test writing the JSON, the process and the
  comparison. Today the spike's `LeanModel` does all three by hand, about 100 lines.
- **Process management.** Start it once per test class or per run, restart it if it dies, time
  out an answer that never comes, and stop it at the end. proptastic has no lifecycle hook for
  this (gap below), so the spike uses JUnit's `@BeforeAll` and `@AfterAll` and a static field.
- **The data format.** JSON lines are enough for plain values and easy to read when something goes
  wrong. A feature would want a schema both sides share (Protobuf, as Cedar uses, or JSON with a
  declared shape), so a model and the Java can't drift on field names. Larger inputs and many
  tries would want Protobuf for speed; at 50 µs a try JSON isn't the bottleneck yet.
- **The build.** `lake build` before the tests, and a clear message when Lean isn't installed.
  The spike's Gradle `Exec` task is the simplest version.

### Gaps found in proptastic's API

- **No lifecycle hook** to start an external process once for a property or a run, and stop it
  after. JUnit's `@BeforeAll` works but ties the oracle to the test framework.
- **No "agrees with" form.** A differential check has two answers, and the failure would read
  better naming which side said what (`model says … / code says …`) than as `expected`/`but was`.
- **The `rerun:` line** hardcodes `./gradlew test`, which doesn't run a property in another
  source set (known, on the board).
- **Shrinking stops short on maps** about half the time: entries that play no part in the failure
  are kept (`bob = 0`, `carol = 0` above). Related to the "shrinking can stop short" item on the
  board.

## Limits

- **The model has to be trusted to match the spec.** If the model and the Java share a
  misunderstanding, they agree, and the property passes. Writing the model separately, plainly,
  and short is the defence. Mutating the model to see if its theorems notice is another (the
  research note's recommendation 1).
- **The proof is about the model only.** `transfer_keeps_total` says nothing about Java; the
  property only shows Java agrees with the model on the inputs it tried.
- **The model uses `Int`, Java uses `long`.** Inputs stay far from overflow, so they agree here;
  a model of overflow would need a fixed-width type.
- **What it compares is what it sees.** The spike compares balances after one transfer. A model
  of a list of operations, or of refusals as results, would catch more.
