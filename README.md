# proptastic

<img src=".github/pom.webp" alt="Pom, proptastic's pomegranate mascot, smiling" width="150" align="right">

*Say what must hold for every input, and proptastic finds the input where it doesn't.*

[![CI](https://github.com/proptastic/proptastic/actions/workflows/ci.yml/badge.svg)](https://github.com/proptastic/proptastic/actions/workflows/ci.yml)
[![Docs](https://img.shields.io/badge/docs-docs.proptastic.io-blue)](https://docs.proptastic.io/)
[![Licence](https://img.shields.io/badge/licence-Apache%202.0-blue)](LICENSE)

A test you write by hand checks the inputs you thought of, and bugs live in the ones you didn't.
proptastic is property-based testing for Java and Kotlin, with model-based testing,
coverage-guided fuzzing and concurrency testing built on the same idea, and this is its Java
edition. You say what must hold for every input, a **property**, inside a plain `@Test`.
proptastic tries many inputs against it, and when one fails, shrinks it to the smallest that still
does, and gives you the line that keeps it as a test. The same property can follow a model through
a sequence of steps, be steered by coverage toward inputs that reach new code, or run across
threads to find races and deadlocks.

**[Documentation](https://docs.proptastic.io/)** ·
[Install](https://docs.proptastic.io/getting-started/install/) ·
[Quickstart](https://docs.proptastic.io/getting-started/quickstart/) ·
[Cheatsheet](https://docs.proptastic.io/cheatsheet/) ·
[Patterns](https://docs.proptastic.io/patterns/) ·
[Settings](https://docs.proptastic.io/reference/settings/)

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

aTransferWithAFeeKeepsTheTotal failed after 2 tries (seed 0x4f1c2a9e7b3d5f60)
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

[A bank account](https://docs.proptastic.io/guides/a-bank-account/) builds this property up step
by step.

## Install

proptastic is on Maven Central. Add it to your tests, beside JUnit 5 or any test framework you
use. It needs JDK 17 or later:

```kotlin
testImplementation("io.proptastic:proptastic:1.0.0")
```

The [Install](https://docs.proptastic.io/getting-started/install/) page has Maven, Kotlin and the
agent jar, and the [Quickstart](https://docs.proptastic.io/getting-started/quickstart/) takes you
from a first property to its failure, the pin and the fix.

## Documentation

[docs.proptastic.io](https://docs.proptastic.io/) has the rest. Every example on it is code the
build compiles and runs, and every failure is what that code prints.

- [Cheatsheet](https://docs.proptastic.io/cheatsheet/): the API, a failure and the command line
  on one page, with a PDF to print and pin up.
- [Patterns](https://docs.proptastic.io/patterns/): round trips, invariants, comparing with a
  reference and the rest, each with a property.
- [Stateful testing](https://docs.proptastic.io/guides/stateful-testing/),
  [concurrency](https://docs.proptastic.io/guides/concurrency/) and
  [following a model](https://docs.proptastic.io/guides/follow-a-model/): steps, threads, and
  checking code against a model.
- [Coding agents](https://docs.proptastic.io/agents/): what an agent reads when a property fails,
  and what stays a person's to decide.
- [Reading a failure](https://docs.proptastic.io/concepts/reading-a-failure/) and
  [settings](https://docs.proptastic.io/reference/settings/): every line a failure prints, and
  every `PROPTASTIC_*` setting.

## Editions

proptastic is one library with an edition for each language, checked against one contract, so a
property, a failure and a command read the same in each. This repository is the Java edition, for
Java and Kotlin. The Rust edition is being built to that contract, and the Swift edition is
planned; neither has anything to install yet.

The `proptastic` command, which runs your properties through your own build, searches for longer,
and keeps a counterexample as a test once you say so, is
[proptastic-rs](https://github.com/proptastic/proptastic-rs), and it comes with the Rust edition's
first release. Until then, the installer says so and installs nothing, and you build the command
from a clone of proptastic-rs with `just install`. A Java project doesn't need it: the Gradle and
Maven plugins run the same commands from the build
([Build plugins](https://docs.proptastic.io/guides/build-plugins/)). From that release, one line
installs it on macOS or Linux, and `irm https://proptastic.io/install.ps1 | iex` in PowerShell:

```sh
curl -fsSL https://proptastic.io/install.sh | sh
```

[Editions](https://docs.proptastic.io/editions/) says how far along each one is.

## Status

The Java edition runs under Gradle or Maven, with JUnit 5, JUnit 4, TestNG, Kotest or Spock, on
JDK 17 or later. It checks properties of values, of steps and of threads, shrinks what fails,
keeps the inputs worth trying again, and prints a failure for people and one for coding agents.
1.0.0 is out: [CHANGELOG.md](CHANGELOG.md) says what each release changed, and the changes
waiting for the next are in [changes/](changes/). From 1.0.0, [Compatibility](https://docs.proptastic.io/reference/compatibility/) says what each
release keeps from the one before: your tests, your pins, what a seed draws, the files and the
command line.

## Contributing

Issues and pull requests are welcome. `just start-here` says what the repository is and where
things are, the build's commands are [just](https://just.systems) recipes (`just --list`), and
`just check` runs everything a pull request needs to pass. [AGENTS.md](AGENTS.md) has the
conventions the code is held to, and [VOCABULARY.md](VOCABULARY.md) the vocabulary and what a
failure prints; [contract/v1.json](contract/v1.json) holds the same words in a form a test checks,
for every edition.

## Licence

[Apache License 2.0](LICENSE).
