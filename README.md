# proptastic

*Say what must hold for every input, and proptastic finds the input where it doesn't.*

[![Licence](https://img.shields.io/badge/licence-Apache%202.0-blue)](LICENSE)

proptastic is property-based testing for Java and Kotlin. A test you write by hand checks the
inputs you thought of, and bugs live in the ones you didn't. A property says what must hold for
every input; proptastic draws many inputs inside a plain `@Test`, and when one fails, shrinks it
to the smallest that still does, and gives you the line that keeps it.

It's the Java edition of one library with one vocabulary across Java, Rust and Swift, so a
property, a failure and a command read the same in each.

## What it looks like

A bank charges one percent on every transfer. It charges the fee rounded down, but keeps it
rounded to the nearest cent, so at some amounts a cent appears from nowhere. This property says
a transfer keeps the bank's total, for any balances and any amount:

<!-- snippet: step-2 -->
```java title="BankAccountTest.java"
@Test
void aTransferWithAFeeKeepsTheTotal() {
  forAll(balances(), balances(), amounts())
      .check(
          (aliceHas, bobHas, amount) -> {
            var bank = new BankWithAFee();
            bank.open("alice", aliceHas);
            bank.open("bob", bobHas);
            long totalBefore = bank.total();

            bank.transfer("alice", "bob", amount);

            assertEquals(totalBefore, bank.total());
          });
}
```

proptastic finds the amount nobody thought to test:

<!-- output: bank.BankAccountTest#aTransferWithAFeeKeepsTheTotal -->
```text
expected: <50> but was: <51>

aTransferWithAFeeKeepsTheTotal failed after 10 tries (seed 0x4f1c2a9e7b3d5f60)
  shrunk counterexample:
    aliceHas = 50, bobHas = 0, amount = 50
  fails for any:
    bobHas
  pin it:
    .example(/* aliceHas */ 50L, /* bobHas */ 0L, /* amount */ 50L)
  rerun:
    PROPTASTIC_SEED=0x4f1c2a9e7b3d5f60 ./gradlew test --tests 'BankAccountTest.aTransferWithAFeeKeepsTheTotal'
```

- **The shrunk counterexample** is the smallest input that still fails: at 50 cents the fee
  rounds down to nothing, and the bank keeps a cent anyway.
- **`fails for any`** names the values that played no part, so the bug is in the fee, not in
  bob's balance.
- **`pin it`** is a line to paste after `forAll(…)`, so this input runs first, every time.
- **`rerun`** runs this one test again with the same seed, so it draws the same inputs.

## Install

proptastic hasn't had its first release, so it isn't on Maven Central yet. Until then, build it
from a clone and install it in your local Maven repository (`just` runs the build's recipes; the
build downloads the JDKs it needs):

```sh
git clone https://github.com/proptastic/proptastic.git
cd proptastic
just install
```

Then add it to your tests, beside JUnit 5 or any test framework you use. It needs JDK 17 or
later:

```kotlin
testImplementation("io.proptastic:proptastic:0.1.0")
```

[Install](docs/src/content/docs/getting-started/install.mdx) has Maven, Kotlin and the agent jar.

## Read next

- [Quickstart](docs/src/content/docs/getting-started/quickstart.mdx): write a property, run it, read its failure, pin it, fix it.
- [A bank account](docs/src/content/docs/guides/a-bank-account.mdx): the property above, built up in four steps.
- [Patterns](docs/src/content/docs/patterns/index.mdx): round trips, invariants, oracles and the rest, each with a
  property.
- [Stateful testing](docs/src/content/docs/guides/stateful-testing.mdx), [Concurrency](docs/src/content/docs/guides/concurrency.mdx) and
  [Follow a model](docs/src/content/docs/guides/follow-a-model.mdx): steps, threads, and checking code against a model.
- [Settings](docs/src/content/docs/reference/settings.mdx): every `PROPTASTIC_*` setting.

The docs are the pages under [docs/](docs/src/content/docs/), which GitHub renders until the site has an address of
its own.

## Working on proptastic

`just start-here` says what the repository is and where things are. [AGENTS.md](AGENTS.md) is the
conventions the code is held to, and [VOCABULARY.md](VOCABULARY.md) is the vocabulary and what a
failure prints; [contract/v1.json](contract/v1.json) holds the same words in a form a test
checks, for every edition.

Apache License 2.0: see [LICENSE](LICENSE).
