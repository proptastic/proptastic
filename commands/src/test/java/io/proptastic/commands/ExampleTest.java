package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@code example} on what a real run of a Gradle build left, proptastic-rs's {@code
 * tests/fixtures/calendar}, whose November has 31 days. What it prints is held to proptastic-rs's
 * {@code docs/example.md}, as its {@code tests/example.rs} holds the CLI. The build that checks a
 * pin is a stand-in, as the CLI's test's wrapper is: it fails to compile a pinned line with a
 * string in it, else writes the events {@code run} names, stamped as started now.
 */
class ExampleTest {
  private static final String ID = "c890c8808";
  private static final String PINNED = "        .example(1).via(\"proptastic: c890c8808\")\n";
  private static final String RAN =
      "./gradlew test --rerun --tests calendar.CalendarTest.novemberHas30Days";

  @TempDir Path dir;

  /** How the stand-in build goes: the events it writes, and whether it passes. */
  private record Build(@Nullable Path events, boolean passes) {
    static final Build NONE = new Build(null, true);
  }

  /** {@code example} with {@code args}, the CLI's words: a word its id, an option by its name. */
  private static Run.Answer example(Path project, boolean ci, Build build, String... args) {
    var given = new LinkedHashMap<String, List<String>>();
    for (var arg : args) {
      if (arg.startsWith("--")) {
        var named = arg.substring(2).split("=", 2);
        given.put(named[0], List.of(named.length > 1 ? named[1] : ""));
      } else {
        given.put("id", List.of(arg));
      }
    }
    var example = new Example(Options.of(given), new Run.Said("full", false, Spelling.CLI), ci);
    var plan = example.plan(ExplainTest.modules(project), project, project);
    if (plan.pending().isEmpty()) {
      return example.answer(plan);
    }
    var pinned = example.pin(plan, plan.pending().get());
    long start = System.currentTimeMillis();
    var source = source(project);
    if (source.contains("example(\"")) {
      var tail =
          List.of(
              "CalendarTest.java:30: error: incompatible types: String cannot be converted to"
                  + " Integer",
              "BUILD FAILED");
      throw example.undone(pinned, new Example.Check(RAN, start, false, tail));
    }
    if (build.events() != null) {
      written(build.events(), project.resolve("build/proptastic/events"));
    }
    return example.checked(plan, pinned, new Example.Check(RAN, start, build.passes(), List.of()));
  }

  private static Run.Answer example(Path project, String... args) {
    return example(project, false, Build.NONE, args);
  }

  /** The events in {@code from}, as a run started now wrote them. */
  private static void written(Path from, Path to) {
    try (Stream<Path> events = Files.list(from)) {
      Files.createDirectories(to);
      for (var event : events.toList()) {
        var text =
            Files.readString(event)
                .replaceAll("\"started\":\"[^\"]*\"", "\"started\":\"2999-01-01T00:00:00.000Z\"");
        Files.writeString(to.resolve(event.getFileName().toString()), text);
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static String source(Path project) {
    try {
      return Files.readString(project.resolve("src/test/java/calendar/CalendarTest.java"));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static Optional<String> proposals(Path project) throws IOException {
    var file = project.resolve(".proptastic/proposals.yaml");
    return Files.exists(file) ? Optional.of(Files.readString(file)) : Optional.empty();
  }

  private static String documented(String name) {
    return ExplainTest.documented("example.md", name);
  }

  private static final Build CALENDAR = new Build(Fixtures.dir("cli/calendar/files/events"), true);

  @Test
  void aCounterexampleIsProposedAcceptedAndTakenOutAgain() throws IOException {
    var project = ExplainTest.project(dir);
    assertThat(example(project).stdout()).isEqualTo(documented("list"));
    var reason = "--reason=November has 30 days in every year";
    var proposed = example(project, true, Build.NONE, ID, "--propose", reason);
    assertThat(proposed.stdout()).isEqualTo(documented("propose"));
    var yaml = proposals(project).orElseThrow();
    assertThat(yaml)
        .contains("    at: 'calendar/CalendarTest.java:29'\n")
        .contains("    code: 'forAll(integers().atLeast(1).atMost(3_000))'\n")
        .contains("    found: run\n    when: '2026-12-03T07:02:19.420Z'\n");
    assertThat(example(project).stdout()).contains(" Proposed ─");
    assertThatThrownBy(() -> example(project, true, Build.NONE, ID, "--accept"))
        .isInstanceOfSatisfying(
            Failure.class,
            failure -> {
              assertThat(failure.code().exit()).isEqualTo(1);
              assertThat(failure.rendered()).isEqualTo(documented("ci"));
            });
    var accepted = example(project, false, CALENDAR, ID, "--accept");
    assertThat(accepted.stdout()).isEqualTo(documented("accept"));
    assertThat(source(project))
        .contains("3_000))\n" + PINNED + "        .check(year -> assertTrue");
    assertThat(proposals(project)).isEmpty();
    try (var left = Files.list(project.resolve("build/proptastic/counterexamples"))) {
      assertThat(left).isEmpty();
    }
    assertThat(example(project, ID, "--remove").stdout()).isEqualTo(documented("remove"));
    assertThat(source(project)).doesNotContain("proptastic: c890c8808");
    assertThatThrownBy(() -> example(project, ID, "--remove"))
        .isInstanceOfSatisfying(
            Failure.class, failure -> assertThat(failure.code().exit()).isEqualTo(1))
        .hasMessageContaining("there's no proposal c890c8808, and no line pinning it");
    assertThat(example(project).stdout()).startsWith("nothing is waiting");
  }

  @Test
  void aCounterexamplePinnedByAPersonIsCheckedAndItsFixSeen() throws IOException {
    var project = ExplainTest.project(dir);
    var passes = Files.createDirectories(dir.resolve("passes"));
    var passed =
        Files.readString(
                Fixtures.dir(
                    "cli/calendar/files/events/"
                        + "calendar.CalendarTest_everyMonthHasAtLeast28Days__-54d4a378.json"))
            .replace("everyMonthHasAtLeast28Days", "novemberHas30Days");
    Files.writeString(
        passes.resolve("calendar.CalendarTest_novemberHas30Days__-873013e2.json"), passed);
    var pinned = example(project, false, new Build(passes, true), ID);
    assertThat(pinned.stdout()).contains("passes with it: the fix is in");
    assertThat(source(project)).contains(PINNED);
    var file = project.resolve("src/test/java/calendar/CalendarTest.java");
    Files.writeString(
        file,
        source(project)
            .replace(
                ".via(\"proptastic: c890c8808\")\n",
                ".via(\"proptastic: c890c8808\") // the 1st\n"));
    assertThatThrownBy(() -> example(project, ID, "--remove"))
        .hasMessageContaining("has changed since proptastic pinned it");
  }

  /** The pin stays when the property then fails some other way: the line compiled, and ran. */
  @Test
  void aPinCheckedByAPropertyThatThenGivesUpStays() throws IOException {
    var project = ExplainTest.project(dir);
    var ends = Files.createDirectories(dir.resolve("ends"));
    Files.writeString(
        ends.resolve("calendar.CalendarTest_novemberHas30Days__-873013e2.json"),
        EventTest.text(Fixtures.dir("events/failed-a-health-check.json")));
    var pinned = example(project, false, new Build(ends, false), ID);
    assertThat(pinned.stdout())
        .contains(
            " passes on it, but the property failed with no counterexample: evens failed a health"
                + " check (seed 0x5eed)");
    assertThat(source(project)).contains(PINNED);
  }

  @Test
  void aPinnedLineThatDoesntCompileIsTakenOutAgain() throws IOException {
    var project = ExplainTest.project(dir);
    example(project, ID, "--propose", "--reason=r");
    var file = project.resolve(".proptastic/proposals.yaml");
    Files.writeString(
        file,
        proposals(project).orElseThrow().replace("pin: '.example(1)'", "pin: '.example(\"one\")'"));
    var before = source(project);
    assertThatThrownBy(() -> example(project, ID, "--accept"))
        .isInstanceOfSatisfying(
            Failure.class,
            failure -> {
              assertThat(failure.code().exit()).isEqualTo(1);
              assertThat(failure.rendered())
                  .startsWith(
                      "proptastic: the line pinning c890c8808 in"
                          + " src/test/java/calendar/CalendarTest.java didn't compile, or the build"
                          + " failed before the property ran, so it was taken out again. Its last"
                          + " lines:\n  CalendarTest.java:30: error: incompatible types");
            });
    assertThat(source(project)).isEqualTo(before);
    assertThat(proposals(project)).as("the proposal stays").isPresent();
    var silent = example(project, false, new Build(null, true), ID);
    assertThat(silent.stdout()).contains("wrote no event for the property");
  }

  @Test
  void aChainOrALineItCantEditIsRefusedWithTheLineToPaste() throws IOException {
    var project = ExplainTest.project(dir);
    example(project, ID, "--propose", "--reason=r");
    var file = project.resolve("src/test/java/calendar/CalendarTest.java");
    Files.writeString(
        file,
        source(project)
            .replace(
                "  void novemberHas30Days() {\n", "  void novemberHas30Days() {\n    // moved\n"));
    assertThatThrownBy(() -> example(project, ID, "--accept"))
        .isInstanceOfSatisfying(
            Failure.class,
            failure ->
                assertThat(failure.rendered())
                    .isEqualTo(
                        "proptastic: c890c8808 wasn't pinned, as line 29 of"
                            + " src/test/java/calendar/CalendarTest.java isn't what was proposed"
                            + " now, which was `forAll(integers().atLeast(1).atMost(3_000))`:"
                            + " proptastic changed nothing. Paste this line into the chain of"
                            + " CalendarTest#novemberHas30Days yourself:\n"
                            + "  .example(1).via(\"proptastic: c890c8808\")\n"));
    assertThatThrownBy(() -> example(project, ID))
        .hasMessageContaining("that line has no forAll( now");
    Files.delete(file);
    assertThatThrownBy(() -> example(project, ID))
        .hasMessageContaining("calendar/CalendarTest.java isn't there now");
    assertThat(file).doesNotExist();
  }

  /** {@code project}'s test with a pin put in the property above {@code novemberHas30Days}. */
  private static String pinnedAbove(Path project) throws IOException {
    var first = "integers().atLeast(1).atMost(12), integers().atLeast(1).atMost(3_000))\n";
    var pin = "        .example(2, 1).via(\"proptastic: c00000001\")\n";
    var pinned = source(project).replace(first, first + pin);
    assertThat(pinned).contains(pin);
    Files.writeString(project.resolve("src/test/java/calendar/CalendarTest.java"), pinned);
    return pinned;
  }

  /**
   * The manifest has each {@code forAll}'s line as its last run found it, and a pin put in above
   * moves the ones below down before they run again.
   */
  @Test
  void aProposalBelowOneJustPinnedIsFoundWhereThePinMovedIt() throws IOException {
    var project = ExplainTest.project(dir);
    example(project, ID, "--propose", "--reason=r");
    var pinned = pinnedAbove(project);
    // Its line moved, but its code didn't change, so a prune keeps it.
    assertThat(example(project, "--prune").stdout()).contains("and 0 proposals");
    assertThat(example(project, ID, "--accept").stdout())
        .contains("CalendarTest.java:31, CalendarTest#novemberHas30Days");
    assertThat(source(project))
        .isEqualTo(pinned.replace("        .check(year", PINNED + "        .check(year"));
  }

  @Test
  void aCounterexampleBelowAPinIsProposedAndPinnedOnItsLineNow() throws IOException {
    var project = ExplainTest.project(dir);
    var pinned = pinnedAbove(project);
    example(project, ID, "--propose", "--reason=r");
    assertThat(proposals(project).orElseThrow())
        .contains("    at: 'calendar/CalendarTest.java:30'\n")
        .contains("    code: 'forAll(integers().atLeast(1).atMost(3_000))'\n");
    example(project, ID);
    assertThat(source(project))
        .isEqualTo(pinned.replace("        .check(year", PINNED + "        .check(year"));
  }

  @Test
  void anIdItDoesntKnowOrThatIsntProposedIsSaid() throws IOException {
    var project = ExplainTest.project(dir);
    assertThatThrownBy(() -> example(project, "c00000000"))
        .isInstanceOfSatisfying(
            Failure.class,
            failure -> {
              assertThat(failure.code().exit()).isEqualTo(2);
              assertThat(failure.rendered())
                  .isEqualTo(
                      "proptastic: no counterexample saved has the id c00000000. The ids waiting:"
                          + " c890c8808. To see what's waiting:\n  proptastic example\n");
            });
    assertThatThrownBy(() -> example(project, ID, "--accept"))
        .hasMessageContaining("c890c8808 isn't proposed: it's a counterexample saved");
    assertThatThrownBy(() -> example(project, "c00000000", "--accept"))
        .hasMessageContaining("isn't proposed, so there's nothing to accept");
    delete(project.resolve("build/proptastic/counterexamples"));
    assertThatThrownBy(() -> example(project, "c00000000", "--propose", "--reason=r"))
        .hasMessageContaining("No counterexample is saved now");
  }

  @Test
  void aCounterexampleWhoseEventIsGoneHasNoPinLine() throws IOException {
    var project = ExplainTest.project(dir);
    delete(project.resolve("build/proptastic/events"));
    assertThatThrownBy(() -> example(project, ID))
        .isInstanceOfSatisfying(
            Failure.class, failure -> assertThat(failure.code().exit()).isEqualTo(1))
        .hasMessageContaining("has no pin line to insert");
  }

  @Test
  void pruneDropsWhatNoPropertyHasAndProposalsWhoseLineChanged() throws IOException {
    var project = ExplainTest.project(dir);
    example(project, ID, "--propose", "--reason=r");
    var yaml = proposals(project).orElseThrow();
    var gone =
        yaml.replace("- id: c890c8808", "- id: c11111111")
            .replace("calendar.CalendarTest#novemberHas30Days()", "calendar.CalendarTest#gone()");
    var moved =
        yaml.replace("- id: c890c8808", "- id: c22222222")
            .replace("CalendarTest.java:29", "CalendarTest.java:28");
    Files.writeString(
        project.resolve(".proptastic/proposals.yaml"), yaml + body(gone) + body(moved));
    var orphan =
        project.resolve(
            "build/proptastic/counterexamples/calendar.CalendarTest_gone__-e1f448bb.txt");
    Files.writeString(orphan, "id=c33333333\nseed=1\nchoices=0/1\n");
    assertThat(example(project, "--prune").stdout())
        .isEqualTo(
            "pruned 1 counterexample whose property has gone, and 2 proposals whose property has"
                + " gone or whose line changed: c11111111 and c22222222. A prune has no undo: a"
                + " run saves a counterexample again when its property fails.\n");
    assertThat(orphan).doesNotExist();
    assertThat(proposals(project).orElseThrow()).contains("- id: c890c8808");
    assertThat(example(project, "--prune").stdout()).startsWith("pruned 0 counterexamples");
  }

  @Test
  void aPluginWritesEachCommandItOffersItsOwnWay() {
    var project = ExplainTest.project(dir);
    var maven = new Spelling("./mvnw proptastic", Spelling.Style.GOAL, "");
    var example =
        new Example(Options.of(java.util.Map.of()), new Run.Said("concise", false, maven), false);
    var plan = example.plan(ExplainTest.modules(project), project, project);
    assertThat(example.answer(plan).stdout())
        .endsWith(
            " Next: ./mvnw proptastic:example -Dproptastic.id=c890c8808 · or propose: ./mvnw"
                + " proptastic:example -Dproptastic.id=c890c8808 -Dproptastic.propose"
                + " -Dproptastic.reason=\"<why>\"\n");
  }

  /** A proposals file's proposals, without its header. */
  private static String body(String yaml) {
    var lines = new ArrayList<String>();
    boolean in = false;
    for (var line : yaml.lines().toList()) {
      in = in || line.startsWith("  - id:");
      if (in) {
        lines.add(line + "\n");
      }
    }
    return String.join("", lines);
  }

  private static void delete(Path dir) throws IOException {
    try (Stream<Path> files = Files.walk(dir)) {
      for (var file : files.sorted(java.util.Comparator.reverseOrder()).toList()) {
        Files.delete(file);
      }
    }
  }
}
