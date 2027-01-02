package io.proptastic.maven;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The plugin in real builds: a copy of sample-maven with the plugin as a build extension, run by
 * the sample's own Maven wrapper against the build's repository. Maven, and all it fetches, go in a
 * directory inside the build, never ~/.m2.
 */
class MavenPluginTest {
  private static final Path DIR = Path.of(System.getProperty("maven.dir"));
  private static final Path LOCAL = DIR.resolve("repository");
  private static final Pattern ID = Pattern.compile("c[0-9a-f]{8}");

  /** What a build printed, and how it exited. */
  record Built(int exit, String output) {}

  /** The plugin as published now, not as a test before this one fetched it. */
  @BeforeAll
  static void published() throws IOException {
    delete(LOCAL.resolve("io/proptastic"));
  }

  /**
   * A copy of sample-maven called {@code name}, with the plugin, configured with {@code
   * configuration}.
   */
  static Path project(String name, String configuration) throws IOException {
    var dir = DIR.resolve(name);
    delete(dir);
    var sample = Path.of(System.getProperty("sample"));
    try (Stream<Path> files = Files.walk(sample)) {
      for (var file :
          files.filter(each -> !sample.relativize(each).startsWith("target")).toList()) {
        var target = dir.resolve(sample.relativize(file).toString());
        if (Files.isDirectory(file)) {
          Files.createDirectories(target);
        } else {
          Files.copy(file, target);
        }
      }
    }
    var repo = Path.of(System.getProperty("repo")).toUri().toString();
    var pom = Files.readString(dir.resolve("pom.xml"));
    var plugin =
        "      <plugin>\n        <groupId>io.proptastic</groupId>\n"
            + "        <artifactId>proptastic-maven-plugin</artifactId>\n"
            + "        <version>${proptastic.version}</version>\n"
            + "        <extensions>true</extensions>\n"
            + "        <configuration>"
            + configuration
            + "</configuration>\n      </plugin>\n    </plugins>";
    var repositories =
        "<repositories><repository><id>build</id><url>REPO</url></repository></repositories>\n"
            + "  <pluginRepositories><pluginRepository><id>build</id><url>REPO</url>"
            + "</pluginRepository></pluginRepositories>\n  <build>";
    Files.writeString(
        dir.resolve("pom.xml"),
        pom.replace("    </plugins>", plugin)
            .replace("  <build>", repositories.replace("REPO", repo)));
    return dir;
  }

  /** The sample's Maven wrapper in {@code project}, on {@code jdk}, with {@code args}. */
  static Built mvnOn(String jdk, Path project, String... args) {
    var command = new ArrayList<>(List.of(project.resolve("mvnw").toString(), "-B"));
    command.add("-Dmaven.repo.local=" + LOCAL);
    command.add("-Dproptastic.version=" + System.getProperty("version"));
    command.addAll(List.of(args));
    var builder = new ProcessBuilder(command).directory(project.toFile()).redirectErrorStream(true);
    var environment = builder.environment();
    environment.keySet().removeIf(name -> name.startsWith("PROPTASTIC_") || name.equals("CI"));
    environment.remove("FORCE_COLOR");
    environment.put("MAVEN_USER_HOME", DIR.resolve("home").toString());
    environment.put("JAVA_HOME", System.getProperty(jdk + ".home"));
    try {
      var process = builder.start();
      var output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
      assertThat(process.waitFor(10, TimeUnit.MINUTES)).isTrue();
      return new Built(process.exitValue(), output);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }

  static Built mvn(Path project, String... args) {
    return mvnOn("jdk25", project, args);
  }

  @Test
  void runRegistersThePropertiesThenRunsTheOnesChosenWithTheSettingsAsked() throws IOException {
    var project = project("run", "<tries>7</tries>");
    var first = mvn(project, "proptastic:run", "-Dproptastic.seed=0x5eed");
    assertThat(first.exit()).as(first.output()).isEqualTo(1);
    assertThat(first.output())
        .contains("✗ SurefireProperties#aFailurePrintsMavensRerunLine  counterexample c")
        .contains("rerun: ./mvnw proptastic:run -Dproptastic.only=")
        .contains("registered 5 properties; later runs run only those")
        .contains("target/proptastic/report/report.json");
    var chosen = mvn(project, "proptastic:run", "-Dproptastic.only=reversesTwice");
    assertThat(chosen.exit()).as(chosen.output()).isZero();
    assertThat(chosen.output())
        .contains(" Properties  ✓ 1 passed (1)")
        .contains("Ran  ./mvnw proptastic:run -Dproptastic.only=reversesTwice")
        .doesNotContain("sortsAsTheJdkDoes");
    var report = project.resolve("target/proptastic/report/report.json");
    assertThat(Files.readString(report)).contains("\"tries\": 7");
    var beaten =
        mvn(project, "proptastic:run", "-Dproptastic.only=reversesTwice", "-Dproptastic.tries=9");
    assertThat(beaten.exit()).as(beaten.output()).isZero();
    assertThat(Files.readString(report)).contains("\"tries\": 9");
    var skipped =
        mvn(
            project,
            "proptastic:run",
            "-Dproptastic.only=reverses*,sorts*",
            "-Dproptastic.skip=sorts*");
    assertThat(skipped.exit()).as(skipped.output()).isZero();
    assertThat(skipped.output())
        .contains(
            "Ran  ./mvnw proptastic:run -Dproptastic.only='reverses*,sorts*' -Dproptastic.skip='sorts*'")
        .doesNotContain("sortsAsTheJdkDoes");
  }

  @Test
  void explainExampleAndCorpusAnswerFromWhatTheRunLeft() throws IOException {
    var project = project("commands", "<corpusRecord>true</corpusRecord>");
    // the counterexample's pin line is a List.of(…), which the sample doesn't import
    var source = project.resolve("src/test/java/com/example/SurefireProperties.java");
    Files.writeString(
        source,
        Files.readString(source)
            .replace(
                "import java.util.HashSet;\n",
                "import java.util.HashSet;\nimport java.util.List;\n"));
    mvn(project, "proptastic:run", "-Dproptastic.seed=0x5eed");
    var listed = mvn(project, "proptastic:explain");
    assertThat(listed.exit()).as(listed.output()).isZero();
    assertThat(listed.output())
        .contains(" ✗ SurefireProperties#aFailurePrintsMavensRerunLine")
        .contains(" Next: ./mvnw proptastic:explain -Dproptastic.property=")
        .doesNotContain("Tests run:");
    var card =
        mvn(project, "proptastic:explain", "-Dproptastic.property=aFailurePrintsMavensRerunLine");
    assertThat(card.output())
        .contains("  ✗ FAILED  SurefireProperties#aFailurePrintsMavensRerunLine")
        .contains(" Next: ./mvnw proptastic:example -Dproptastic.id=c");
    var matched = ID.matcher(mvn(project, "proptastic:example").output());
    assertThat(matched.find()).isTrue();
    var id = matched.group();
    var pinned = mvn(project, "proptastic:example", "-Dproptastic.id=" + id);
    assertThat(pinned.exit()).as(pinned.output()).isZero();
    assertThat(pinned.output())
        .contains("pinned " + id + " in src/test/java/com/example/SurefireProperties.java:")
        .contains(
            "and ./mvnw proptastic:run"
                + " -Dproptastic.only='com.example.SurefireProperties#aFailurePrintsMavensRerunLine()'"
                + " -Dproptastic.replay still fails on it")
        .contains("  ./mvnw proptastic:example -Dproptastic.id=" + id + " -Dproptastic.remove");
    var removed =
        mvn(project, "proptastic:example", "-Dproptastic.id=" + id, "-Dproptastic.remove");
    assertThat(removed.output()).contains("took out the line pinning " + id);
    var corpus = mvn(project, "proptastic:corpus");
    assertThat(corpus.exit()).as(corpus.output()).isZero();
    assertThat(corpus.output())
        .contains(" Inputs kept ───")
        .contains("  SurefireProperties#aFailurePrintsMavensRerunLine")
        .contains("the corpus is a cache; a fuzz run rebuilds it");
  }

  @Test
  void doctorReadsTheProjectAndRunsNoTest() throws IOException {
    var project = project("doctor", "");
    var source = project.resolve("src/test/java/com/example/SurefireProperties.java");
    Files.writeString(
        source.resolveSibling("CartProps.java"),
        "package com.example;\n\nclass CartProps {\n  // the sample's build leaves this name out\n"
            + "  void holds() {\n"
            + "    io.proptastic.Proptastic.forAll(io.proptastic.Proptastic.integers())"
            + ".check(number -> {});\n  }\n}\n");
    var before = mvn(project, "proptastic:doctor");
    assertThat(before.exit()).as(before.output()).isZero();
    assertThat(before.output())
        .contains("and no run of them on record here")
        .contains("     fix  ./mvnw proptastic:run   if one has passed already, the page has the")
        .contains("   Waiting  5 checks need a run\n")
        .doesNotContain("Tests run:");
    mvn(project, "proptastic:run", "-Dproptastic.seed=0x5eed");
    var after = mvn(project, "proptastic:doctor");
    assertThat(after.exit()).as(after.output()).isZero();
    assertThat(after.output())
        .contains(" ! 2 test files have properties that no run on record had  not-run\n")
        .contains("     CartProps.java\n     FailsafeIT.java\n")
        .contains("     fix  ./mvnw verify   to run every test once\n")
        .doesNotContain("Tests run:");
    // with no <includes>, Surefire goes by its own names, which this class hasn't
    var pom = project.resolve("pom.xml");
    Files.writeString(pom, Files.readString(pom).replaceAll("(?s)<includes>.*?</includes>", ""));
    assertThat(mvn(project, "proptastic:doctor").output())
        .contains("     Maven runs only classes named Test…, …Test, …Tests or …TestCase.\n")
        .contains("     fix  rename CartProps.java, or list it in the <includes>");
    Files.writeString(
        pom,
        Files.readString(pom)
            .replace(
                "<configuration></configuration>",
                "<configuration><tries>1k</tries></configuration>"));
    var broken = mvn(project, "proptastic:doctor");
    assertThat(broken.exit()).as(broken.output()).isNotZero();
    assertThat(broken.output())
        .contains(" ✗ PROPTASTIC_TRIES is 1k, which isn't a whole number, so every property fails")
        .contains("     fix  change tries in the plugin's <configuration>, such as 1000\n");
  }

  @Test
  void aPinThatDoesntCompileIsTakenOutAgainAfterTheBuildFails() throws IOException {
    var project = project("compile", "");
    mvn(project, "proptastic:run", "-Dproptastic.seed=0x5eed");
    var matched = ID.matcher(mvn(project, "proptastic:example").output());
    assertThat(matched.find()).isTrue();
    var id = matched.group();
    var source = project.resolve("src/test/java/com/example/SurefireProperties.java");
    var before = Files.readString(source);
    // the sample doesn't import List, which the counterexample's pin line, List.of(0, 0), needs
    var failed = mvn(project, "proptastic:example", "-Dproptastic.id=" + id);
    assertThat(failed.exit()).isNotZero();
    assertThat(failed.output())
        .contains("COMPILATION ERROR")
        .contains(
            "proptastic: the line pinning "
                + id
                + " in src/test/java/com/example/SurefireProperties.java didn't compile");
    assertThat(Files.readString(source)).isEqualTo(before);
  }

  @Test
  void fuzzSearchesWithTheWorkerOnJdk25AndInARoundBelow24() throws IOException {
    var project = project("fuzz", "");
    mvn(project, "proptastic:run", "-Dproptastic.seed=0x5eed");
    var guided =
        mvn(project, "proptastic:fuzz", "-Dproptastic.for=3s", "-Dproptastic.only=reversesTwice");
    assertThat(guided.exit()).as(guided.output()).isZero();
    assertThat(guided.output())
        .contains(
            "fuzz: coverage-guided, counting branches in com/example/: 1 worker, proptastic-fuzz")
        .contains("fuzz: searching 1 of 5 properties, for 3s")
        .contains("nothing found");
    var rounds =
        mvnOn(
            "jdk17",
            project,
            "proptastic:fuzz",
            "-Dproptastic.for=3s",
            "-Dproptastic.only=reversesTwice");
    assertThat(rounds.exit()).as(rounds.output()).isZero();
    assertThat(rounds.output())
        .contains(
            "fuzz: host rounds, not coverage-guided: the test JDK is 17, and the agent needs 24")
        .contains("nothing found");
  }

  static void delete(Path dir) throws IOException {
    if (!Files.exists(dir)) {
      return;
    }
    try (Stream<Path> files = Files.walk(dir)) {
      for (var file : files.sorted(Comparator.reverseOrder()).toList()) {
        Files.delete(file);
      }
    }
  }

  @Test
  void theModelGoalsWriteAndCheckASpecsGraphAndTheTestsFollowItWithTlc() throws IOException {
    var project = project("models", "");
    var tla = Files.createDirectories(project.resolve("models/tla"));
    Files.writeString(
        tla.resolve("Counter.tla"),
        """
        ---- MODULE Counter ----
        EXTENDS Naturals
        CONSTANT Max
        VARIABLE i
        Init == i = 0
        Increment == i < Max /\\ i' = i + 1
        Reset == i > 0 /\\ i' = 0
        Next == Increment \\/ Reset
        ====
        """);
    Files.writeString(tla.resolve("Counter.cfg"), "CONSTANT Max = 3\nINIT Init\nNEXT Next\n");
    Files.writeString(
        project.resolve("src/test/java/com/example/CounterSpecTest.java"),
        """
        package com.example;

        import static io.proptastic.Proptastic.*;
        import static org.junit.jupiter.api.Assertions.assertTrue;

        import java.util.Map;
        import org.junit.jupiter.api.Test;

        class CounterSpecTest {
          static final class Counter {
            long count;
          }

          @Test
          void theCounterFollowsItsSpec() {
            var steps =
                steps(Counter::new)
                    .step("increment", counter -> { counter.count++; })
                    .step("reset", counter -> { counter.count = 0; });
            forAll(steps)
                .follows(spec("Counter", counter -> Map.of("i", counter.count),
                    counter -> counter.count <= 3));
          }

          @Test
          void theTestsHaveTlc() {
            assertTrue(System.getenv("PROPTASTIC_TLC").endsWith("tla2tools-1.7.4.jar"));
          }
        }
        """);
    var unwritten = mvn(project, "proptastic:tlc-check");
    assertThat(unwritten.exit()).as(unwritten.output()).isNotZero();
    assertThat(unwritten.output())
        .contains(
            "proptastic: models/tla/Counter.dot isn't the graph TLC dumps from the spec:"
                + " ./mvnw proptastic:tlc writes it again, to commit");
    var written = mvn(project, "proptastic:tlc");
    assertThat(written.exit()).as(written.output()).isZero();
    assertThat(written.output()).contains("proptastic: wrote models/tla/Counter.dot");
    var verified =
        mvn(project, "verify", "-Dtest=CounterSpecTest", "-Dsurefire.failIfNoSpecifiedTests=false");
    assertThat(verified.exit()).as(verified.output()).isZero();
    assertThat(verified.output())
        .contains("proptastic-tlc-fetch")
        .contains("proptastic-tlc-check")
        .contains("Tests run: 2, Failures: 0");
    Files.writeString(tla.resolve("Counter.cfg"), "CONSTANT Max = 4\nINIT Init\nNEXT Next\n");
    var drifted = mvn(project, "proptastic:tlc-check");
    assertThat(drifted.output()).contains("models/tla/Counter.dot isn't the graph TLC dumps");
    Files.writeString(tla.resolve("Counter.cfg"), "CONSTANT Max = 100000\nINIT Init\nNEXT Next\n");
    var past = mvn(project, "proptastic:tlc");
    assertThat(past.exit()).as(past.output()).isZero();
    assertThat(past.output())
        .contains("proptastic: deleted models/tla/Counter.dot")
        .contains("proptastic: models/tla/Counter.tla has more than 10,000 states");
    assertThat(tla.resolve("Counter.dot")).doesNotExist();
    var traced =
        mvn(project, "verify", "-Dtest=CounterSpecTest", "-Dsurefire.failIfNoSpecifiedTests=false");
    assertThat(traced.exit()).as(traced.output()).isZero();
    assertThat(traced.output()).contains("(TLC traces: ").contains("Tests run: 2, Failures: 0");
  }
}
