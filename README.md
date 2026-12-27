# proptastic for Java and Kotlin

<img src=".github/pom.webp" alt="Pom, proptastic's pomegranate mascot, smiling" width="150" align="right">

*Say what must hold for every input, and proptastic finds the input where it doesn't.*

[![CI](https://github.com/proptastic/proptastic/actions/workflows/ci.yml/badge.svg)](https://github.com/proptastic/proptastic/actions/workflows/ci.yml)
[![Docs](https://img.shields.io/badge/docs-docs.proptastic.io-blue)](https://docs.proptastic.io/)
[![Licence](https://img.shields.io/badge/licence-Apache%202.0-blue)](LICENSE)

An example-based test checks the inputs you thought of, and the bug is often in one you didn't.
A property says what must hold for every input, and proptastic draws input after input, shrinks a
failure to the smallest input that still fails, prints the line that pins it as an example, and
gives you the seed that replays it.

This repository holds two things:

- **The Java library,** `io.proptastic:proptastic`, for Java and Kotlin, with
  `proptastic-kotlin`, `proptastic-internet`, `proptastic-agent` and `proptastic-fuzz` beside it.
  It's the Java edition of proptastic, built to the one contract every edition keeps.
- **The Gradle and Maven plugins,** which run the `proptastic` command's jobs from the build
  itself: making the settings reach the tests, searching for longer, saying what a run knows of
  each property, and keeping a counterexample as an example once you say so.

**[Documentation](https://docs.proptastic.io/)** ·
[Editions](https://docs.proptastic.io/editions/) ·
[Quickstart](https://docs.proptastic.io/getting-started/quickstart/) ·
[Cheatsheet](https://docs.proptastic.io/cheatsheet/) ·
[Build plugins](https://docs.proptastic.io/guides/build-plugins/)

## A property in Java

Add the library from Maven Central:

```kotlin
testImplementation("io.proptastic:proptastic:1.3.0")
```

It needs JDK 17 or later. A property is a chain inside a plain `@Test`, so JUnit 5 or 6, JUnit 4,
TestNG, Kotest and Spock run it as they run any other test. Here is a sort that goes through a set
on the way, and a set keeps one of each:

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

Its test checks one example, and the example passes. Beside it, a property says that sorting
keeps a list's size, for every list:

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

It fails with the check's own message, then which property failed and how, the smallest input
that fails, the `.example(…)` that pins it, and the command that runs it again from its seed. This
is the repository's quickstart sample, as
[gradle.txt](sample-frameworks/quickstart/gradle.txt) holds it:

<!-- capture: sample-frameworks/quickstart/gradle.txt -->
```text title="./gradlew test"
SortTest > sortKeepsSize() FAILED
    io.proptastic.core.PropertyFailure: ↳ assertEquals(xs.size(), Sort.sort(xs).size())   SortTest.java:19
    expected: <2> but was: <1>

    sortKeepsSize failed after 1 try (seed 0x5eed)
      shrunk counterexample: xs = [0, 0]
                     pin it: .example(List.of(0, 0))
                      rerun: PROPTASTIC_SEED=0x5eed ./gradlew test --tests 'SortTest.sortKeepsSize'

        Caused by:
        org.opentest4j.AssertionFailedError: expected: <2> but was: <1>
```

Two equal numbers sort to one. Paste the `pin it` line after `forAll(…)` and that input runs
first, every time. The [Quickstart](https://docs.proptastic.io/getting-started/quickstart/) goes
on to the fix, and [Install](https://docs.proptastic.io/getting-started/install/) has Maven,
Kotlin and the agent jar.

## Running it from the build

Your build runs your properties with nothing else. For the jobs around them, add the Gradle
plugin, `io.proptastic`, or the Maven plugin, `io.proptastic:proptastic-maven-plugin`:

```sh
./gradlew proptasticRun          # run the properties, with the settings asked for
./gradlew proptasticExplain      # what the last run knows of each property
./gradlew proptasticExample      # the counterexamples waiting to be kept
./gradlew proptasticFuzz         # search for longer
```

On Maven the goals are `proptastic:run`, `proptastic:explain`, `proptastic:example`,
`proptastic:fuzz` and `proptastic:corpus`. Each setting goes in the plugin's block, and each option
is a property: `--only=X` is `-Pproptastic.only=X` on Gradle and `-Dproptastic.only=X` on Maven.
`only='*RoundTrip*'` runs the properties whose names match, and `skip` leaves some out.
[Build plugins](https://docs.proptastic.io/guides/build-plugins/) has the rest.

## One library, one command

proptastic is a library your tests call, with an edition for each language, and a command,
`proptastic`, which runs any of them through the project's own build. The plugins run the same
commands, so a Gradle or Maven project doesn't need it; for other builds, or to run it by hand,
[install it](#install). Its source is [proptastic-rs](https://github.com/proptastic/proptastic-rs).
[Editions](https://docs.proptastic.io/editions/) lists the editions.

## Install

The library is the one line of `testImplementation` above, from Maven Central, and the
[API reference on javadoc.io](https://javadoc.io/doc/io.proptastic/proptastic/latest/) documents every
public type of it. [Install](https://docs.proptastic.io/getting-started/install/) has Maven,
Kotlin, the plugins and the agent jar. On macOS or Linux, the command's installer puts its latest
release in `~/.proptastic` and links `proptastic` into `~/.local/bin`:

```sh
curl -fsSL https://proptastic.io/install.sh | sh
```

On Windows, in PowerShell:

```powershell
irm https://proptastic.io/install.ps1 | iex
```

Each checks the download against the release's `SHA256SUMS`. Run it again to update. To uninstall,
delete `~/.proptastic` and the link `~/.local/bin/proptastic`; on Windows, delete
`%USERPROFILE%\.proptastic` and take its `bin` folder out of your user `Path`.

## Status

The Java edition runs under Gradle or Maven, with JUnit 5 or JUnit 6, JUnit 4, TestNG, Kotest or
Spock, on JDK 17 or later. It checks properties of values, of steps and of threads, shrinks what
fails, keeps the inputs worth trying again, and prints a failure for people and one for coding
agents. [CHANGELOG.md](CHANGELOG.md) says what each release changed, and the changes waiting for the
next are in [changes/](changes/).
[Compatibility](https://docs.proptastic.io/reference/compatibility/) says what each release keeps
from the one before: your tests, your pins, what a seed draws, the files and the command line.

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
