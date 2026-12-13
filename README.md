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

`Sort.sort` should put a list of numbers in order. It goes through a set on the way, and a set
keeps one of each:

<!-- snippet: quickstart-sort -->
```java title="src/main/java/Sort.java"
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

class Sort {
  /** The numbers, smallest first. */
  static List<Integer> sort(List<Integer> numbers) {
    return new ArrayList<>(new TreeSet<>(numbers));
  }
}
```

Its test checks one example, and the example passes. Beside it is a property: for every list of
numbers, sorting keeps its size.

<!-- snippet: quickstart-test -->
```java title="src/test/java/SortTest.java"
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.integers;
import static io.proptastic.Proptastic.lists;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class SortTest {
  @Test
  void sortsThreeNumbers() {
    assertEquals(List.of(1, 2, 3), Sort.sort(List.of(3, 1, 2)));
  }

  @Test
  void sortKeepsSize() {
    var ints = lists(integers());
    forAll(ints).check(xs -> assertEquals(xs.size(), Sort.sort(xs).size()));
  }
}
```

proptastic tries lists until one fails, then shrinks it to the smallest that still does:

<!-- capture: sample-frameworks/quickstart/gradle.txt -->
```text title="./gradlew test"
SortTest > sortKeepsSize() FAILED
    io.proptastic.core.PropertyFailure: expected: <2> but was: <1>

    sortKeepsSize failed after 1 try (seed 0x5eed)
      shrunk counterexample: xs = [0, 0]
                     pin it: .example(List.of(0, 0))
                      rerun: PROPTASTIC_SEED=0x5eed ./gradlew test --tests 'SortTest.sortKeepsSize'

        Caused by:
        org.opentest4j.AssertionFailedError: expected: <2> but was: <1>
```

- **The shrunk counterexample** is the smallest list that still fails: two equal numbers, and the
  sort gives back one.
- **`pin it`** is a line to paste after `forAll(…)`, so this input runs first, every time.
- **`rerun`** runs this one test again with the same seed, so it draws the same inputs.

The [Quickstart](https://docs.proptastic.io/getting-started/quickstart/) takes this example from
its first run to the fix, and [A bank account](https://docs.proptastic.io/guides/a-bank-account/)
finds a cent that appears from nowhere in a transfer with a fee.

## Install

proptastic is on Maven Central. Add it to your tests, beside JUnit 5 or any test framework you
use. It needs JDK 17 or later:

```kotlin
testImplementation("io.proptastic:proptastic:1.2.0")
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

proptastic has editions for other languages, built to one contract, so a property, a failure and
a command read the same in each. This repository is the Java edition, for Java and Kotlin.
[Editions](https://docs.proptastic.io/editions/) lists them all.

The `proptastic` command runs your properties through your own build, searches for longer, and
keeps a counterexample as a test once you say so. A Java project doesn't need it: the Gradle and
Maven plugins run the same commands from the build
([Build plugins](https://docs.proptastic.io/guides/build-plugins/)). To install it on macOS or
Linux, or with `irm https://proptastic.io/install.ps1 | iex` in PowerShell:

```sh
curl -fsSL https://proptastic.io/install.sh | sh
```

Its source is [proptastic-rs](https://github.com/proptastic/proptastic-rs).

## Status

The Java edition runs under Gradle or Maven, with JUnit 5, JUnit 4, TestNG, Kotest or Spock, on
JDK 17 or later. It checks properties of values, of steps and of threads, shrinks what fails,
keeps the inputs worth trying again, and prints a failure for people and one for coding agents.
[CHANGELOG.md](CHANGELOG.md) says what each release changed, and the changes waiting for the next
are in [changes/](changes/). [Compatibility](https://docs.proptastic.io/reference/compatibility/)
says what each release keeps from the one before: your tests, your pins, what a seed draws, the
files and the command line.

## Contributing

Issues and pull requests are welcome. `just start-here` says what the repository is and where
things are, the build's commands are [just](https://just.systems) recipes (`just --list`), and
`just check` runs everything a pull request needs to pass. [AGENTS.md](AGENTS.md) has the
conventions the code is held to, and [VOCABULARY.md](VOCABULARY.md) the vocabulary and what a
failure prints; [contract/v1.json](contract/v1.json) holds the same words in a form a test checks,
for every edition. To report a vulnerability, see [SECURITY.md](SECURITY.md). Everyone taking part
agrees to the [Code of Conduct](CODE_OF_CONDUCT.md).

## Licence

[Apache License 2.0](LICENSE).
