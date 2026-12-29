package io.proptastic;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import io.proptastic.core.Agent;
import io.proptastic.core.Events;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Report;
import io.proptastic.core.Setting;
import io.proptastic.core.Settings;
import io.proptastic.core.Statistics;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;
import org.opentest4j.AssertionFailedError;

/** What a failure says, and where else it goes: the output design, piece by piece. */
class OutputTest {
  @TempDir Path dir;

  @BeforeEach
  void quietly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.DIR, dir.toString());
  }

  @AfterEach
  void asBefore() {
    for (var key :
        List.of(
            Settings.REPLAY,
            Settings.DIR,
            Settings.SEED,
            Statistics.SETTING,
            Agent.SETTING,
            Events.SETTING,
            Settings.BUDGET)) {
      System.clearProperty(key);
    }
  }

  private static PropertyFailure failure(Executable property) {
    return assertThrows(PropertyFailure.class, property);
  }

  /** The line of this file {@code failed}'s check threw at, as its stack names it. */
  private static int lineOf(PropertyFailure failed) {
    for (var frame : failed.getCause().getStackTrace()) {
      if (frame.getClassName().startsWith(OutputTest.class.getName())) {
        return frame.getLineNumber();
      }
    }
    throw new AssertionError("no frame of OutputTest", failed);
  }

  /** The source line {@code failed} leads with: {@code statement} at its line of this file. */
  private static String sourceLine(PropertyFailure failed, String statement) {
    return "↳ " + statement + "   OutputTest.java:" + lineOf(failed) + "\n";
  }

  private static void sortBySetKeepsSize(long seed) {
    forAll(lists(integers()))
        .seed(seed)
        .check(xs -> assertEquals(xs.size(), new TreeSet<>(xs).size()));
  }

  @Test
  void theAssertionComesFirstThenTheReport() {
    var failed = failure(() -> sortBySetKeepsSize(0x5eed));
    assertEquals(
        sourceLine(failed, "assertEquals(xs.size(), new TreeSet<>(xs).size())")
            + "expected: <2> but was: <1>\n\n"
            + failed.report(),
        failed.getMessage());
    // what an IDE's diff and a build tool read from the original is still there
    assertTrue(failed.isExpectedDefined() && failed.isActualDefined());
    assertEquals(2, failed.getExpected().getValue());
    assertEquals(1, failed.getActual().getValue());
    assertInstanceOf(AssertionFailedError.class, failed.getCause());
    assertEquals(failed.getCause().getStackTrace()[0], failed.getStackTrace()[0]);
  }

  @Test
  void assertJsBlockStaysWholeWithoutItsLeadingBreak() {
    var failed =
        failure(() ->
            forAll(lists(integers()), integers())
                .seed(9)
                .check((xs, value) -> assertThat(xs).contains(value)));
    var assertion = failed.getCause().getMessage();
    assertTrue(assertion.startsWith("\nExpecting ArrayList:"), assertion);
    assertEquals(
        sourceLine(failed, "assertThat(xs).contains(value)")
            + assertion.substring(1).stripTrailing()
            + "\n\n"
            + failed.report(),
        failed.getMessage());
    assertEquals(
        "  shrunk counterexample: xs = [], value = 0", failed.report().lines().toList().get(1));
  }

  @Test
  void assertJsExpectedButWasKeepsItsLayout() {
    var failed =
        failure(() ->
            forAll(lists(integers()))
                .seed(0x5eed)
                .check(xs -> assertThat(new TreeSet<>(xs)).hasSameSizeAs(xs)));
    assertTrue(failed.getCause().getMessage().startsWith("\n"), failed.getCause().getMessage());
    assertTrue(
        failed
            .getMessage()
            .startsWith(
                sourceLine(failed, "assertThat(new TreeSet<>(xs)).hasSameSizeAs(xs)")
                    + "Actual and expected should have same size but actual size is:\n  1\n"),
        failed.getMessage());

    var compared =
        failure(() ->
            forAll(lists(integers()))
                .seed(0x5eed)
                .check(xs -> assertThat(new TreeSet<>(xs).size()).isEqualTo(xs.size())));
    assertEquals(
        sourceLine(compared, "assertThat(new TreeSet<>(xs).size()).isEqualTo(xs.size())")
            + "expected: 2\n but was: 1\n\n"
            + compared.report(),
        compared.getMessage());
    assertTrue(compared.isExpectedDefined() && compared.isActualDefined());
  }

  @Test
  void onlyTheBlankLinesBeforeAMessageGo() {
    var failed =
        failure(() ->
            forAll(integers())
                .seed(1)
                .check(number -> {
                  throw new AssertionError("\r\n  \n  indented\n\n    and below\n");
                }));
    assertEquals(
        sourceLine(
                failed, "throw new AssertionError(\"\\r\\n  \\n  indented\\n\\n    and below\\n\")")
            + "  indented\n\n    and below\n\n"
            + failed.report(),
        failed.getMessage());
  }

  @Test
  void aFailureWithNoMessageIsItsLineThenTheReport() {
    var failed =
        failure(() ->
            forAll(integers())
                .seed(1)
                .check(number -> {
                  throw new AssertionError();
                }));
    assertEquals(
        sourceLine(failed, "throw new AssertionError()") + "\n" + failed.report(),
        failed.getMessage());
  }

  /** JUnit 4's and Truth's comparison failure, by its methods alone. */
  static final class ComparisonFailure extends AssertionError {
    private static final long serialVersionUID = 1L;

    ComparisonFailure() {
      super("expected:<[a]> but was:<[b]>");
    }

    public String getExpected() {
      return "a";
    }

    public String getActual() {
      return "b";
    }
  }

  @Test
  void aComparisonFailureKeepsItsValues() {
    var failed =
        failure(() ->
            forAll(integers())
                .seed(1)
                .check(number -> {
                  throw new ComparisonFailure();
                }));
    assertEquals("a", failed.getExpected().getValue());
    assertEquals("b", failed.getActual().getValue());
  }

  @Test
  void anErrorThatIsntAnAssertionLeadsWithItsType() {
    var failed =
        failure(() ->
            forAll(integers())
                .seed(1)
                .check(number -> {
                  throw new NullPointerException("no trade");
                }));
    assertTrue(
        failed
            .getMessage()
            .startsWith(
                sourceLine(failed, "throw new NullPointerException(\"no trade\")")
                    + "NullPointerException: no trade\n\n"),
        failed.getMessage());
    assertFalse(failed.isExpectedDefined());
  }

  @Test
  void theRerunLineUsesTheHostsCommand() {
    assumeTrue(
        System.getProperty("org.gradle.test.worker") != null, "runs in a Gradle test worker");
    var report =
        failure(() -> forAll(integers()).check(number -> assertTrue(number < 1000)))
            .report()
            .lines()
            .toList();
    var seed = report.get(0).replaceAll(".*\\(seed (0x[0-9a-f]+)\\)$", "$1");
    assertEquals(
        "                  rerun: PROPTASTIC_SEED="
            + seed
            + " ./gradlew test --tests 'OutputTest.theRerunLineUsesTheHostsCommand'",
        report.get(3));
    // a seed in code beats the environment, so a rerun line would mislead: there's none
    assertEquals(3, failure(() -> sortBySetKeepsSize(1)).report().lines().count());
  }

  /** With the CLI running the build, the rerun line is the CLI's, by the property's id. */
  @Test
  void theClisRerunLineNamesThePropertysId() {
    System.setProperty(Setting.COMMANDS.property(), "proptastic");
    try {
      var report =
          failure(() -> forAll(integers()).check(number -> assertTrue(number < 1000)))
              .report()
              .lines()
              .toList();
      var seed = report.get(0).replaceAll(".*\\(seed (0x[0-9a-f]+)\\)$", "$1");
      assertEquals(
          "                  rerun: proptastic run"
              + " --only='io.proptastic.OutputTest#theClisRerunLineNamesThePropertysId()'"
              + " --seed="
              + seed,
          report.get(3));
    } finally {
      System.clearProperty(Setting.COMMANDS.property());
    }
  }

  @Test
  void aWideValueStacksEveryFact() {
    var report =
        failure(() ->
                forAll(strings().ofLength(120)).seed(2).check(text -> assertTrue(text.isEmpty())))
            .report()
            .lines()
            .toList();
    var aaa = "\"" + "a".repeat(120) + "\"";
    assertEquals(
        List.of(
            "  shrunk counterexample:",
            "    text = " + aaa,
            "  fails for any:",
            "    text",
            "  pin it:",
            "    .example(" + aaa + ")"),
        report.subList(1, 7));
  }

  @Test
  void aFlakyFailureSaysSoAndDoesntShrink() {
    var calls = new AtomicInteger();
    var report =
        failure(() ->
                forAll(integers()).seed(7).check(number -> assertTrue(calls.incrementAndGet() > 1)))
            .report();
    var lines = report.lines().toList();
    assertEquals(
        "aFlakyFailureSaysSoAndDoesntShrink failed on try 1, then passed when that input ran again (seed 0x7)",
        lines.get(0));
    assertTrue(lines.get(1).startsWith("  counterexample: number = "), lines.get(1));
    assertTrue(
        lines.get(3).startsWith("  ! flaky: the same input passed and failed"), lines.get(3));
    assertTrue(lines.get(4).startsWith("    time, shared state"), lines.get(4));
  }

  @Test
  void statisticsPrintUnderAFailure() {
    var report =
        failure(() ->
                forAll(lists(integers()))
                    .seed(3)
                    .check(xs -> {
                      classify(xs.isEmpty(), "empty");
                      classify(xs.size() > 5, "longer than 5");
                      assertTrue(xs.size() < 3);
                    }))
            .report();
    var table = report.substring(report.indexOf("\n\n") + 2).lines().toList();
    assertEquals("  classify         tries", table.get(0));
    assertTrue(table.get(1).matches("  empty +\\d+ +\\d+\\.\\d%(  [█▏▎▍▌▋▊▉]+)?"), table.get(1));
    assertTrue(table.get(2).startsWith("  longer than 5 "), table.get(2));
  }

  @Test
  void statisticsPrintOnAPassOnlyWhenAsked() {
    Executable classified =
        () -> forAll(lists(integers())).seed(2).check(xs -> classify(xs.isEmpty(), "empty"));
    assertEquals("", printed(classified));
    System.setProperty(Statistics.SETTING, "on");
    var said = printed(classified).lines().toList();
    assertEquals("statisticsPrintOnAPassOnlyWhenAsked passed 100 tries", said.get(0));
    assertEquals("  classify    tries", said.get(1));
    assertTrue(said.get(2).matches("  empty +\\d+ +\\d+\\.\\d%  [█▏▎▍▌▋▊▉]+"), said.get(2));
  }

  @Test
  void anExhaustivePassSaysItRanEveryWay() {
    var said =
        printed(() -> forAll(booleans()).exhaustively().check(flag -> assertEquals(flag, flag)));
    // the line ends so; the name before it is the caller's, which a runner's stack can move
    assertTrue(said.strip().endsWith(" passed all 2 ways it draws"), said);
  }

  /**
   * A byte or one of its ends is 256 values, drawn 258 ways: a pass of every value counts the ways
   * it ran, as the hint does, so it never says there are more values than there are.
   */
  @Test
  void anExhaustivePassCountsTheWaysNotTheValues() {
    var said =
        printed(() ->
            forAll(oneOf(integers().atLeast(0).atMost(255), elements(0, 255)))
                .exhaustively()
                .check(number -> assertTrue(number <= 255)));
    assertTrue(said.strip().endsWith(" passed all 258 ways it draws"), said);
  }

  @Test
  void anExhaustivePassOfOneWayIsSaidInTheSingular() {
    assertEquals("p passed the 1 way it draws", Exhaustive.passed("p", 1, 0));
    assertEquals("p passed all 1,000 ways it draws · 3 discarded", Exhaustive.passed("p", 1000, 3));
  }

  /**
   * A byte or one of its ends is 256 values, drawn 258 ways: the hint counts the ways, each a try
   * {@code .exhaustively()} runs, so it never says there are more values than there are.
   */
  @Test
  void theHintCountsTheWaysTheDrawsGoNotTheirValues() {
    var said =
        printed(() ->
            forAll(oneOf(integers().atLeast(0).atMost(255), elements(0, 255)))
                .tries(300)
                .check(number -> assertTrue(number <= 255)));
    assertTrue(
        said.strip()
            .endsWith(" passed 300 tries · this draws 258 ways: .exhaustively() checks them all"),
        said);
  }

  @Test
  void theHintIsOnlyForAsManyWaysAsExhaustivelyRuns() {
    var most =
        printed(
            () -> forAll(integers().atLeast(1).atMost(100_000)).tries(100_001).check(number -> {}));
    assertTrue(
        most.strip()
            .endsWith(
                " passed 100,001 tries · this draws 100,000 ways: .exhaustively() checks them all"),
        most);
    assertEquals(
        "",
        printed(() ->
            forAll(integers().atLeast(1).atMost(100_001)).tries(100_001).check(number -> {})));
  }

  @Test
  void oneWayIsSaidInTheSingular() {
    assertEquals(
        "p passed 1 try · this draws 1 way: .exhaustively() checks them all",
        Exhaustive.hint("p", 1, 1));
  }

  private static String printed(Executable property) {
    var out = new ByteArrayOutputStream();
    var was = System.out;
    System.setOut(new PrintStream(out, true, StandardCharsets.UTF_8));
    try {
      property.execute();
    } catch (Throwable e) {
      throw new AssertionError(e);
    } finally {
      System.setOut(was);
    }
    return out.toString(StandardCharsets.UTF_8);
  }

  /** A pass with nothing it had to cover says nothing of what it covered too little. */
  @Test
  void aPassingEventNamesNothingIncompleteWhenNothingWas() throws Exception {
    System.setProperty(Events.SETTING, "true");
    forAll(integers()).seed(0x5eedL).tries(10).check(number -> {});
    var event =
        Files.readString(
            Events.file(
                dir,
                OutputTest.class.getName()
                    + "#aPassingEventNamesNothingIncompleteWhenNothingWas()"));
    assertTrue(event.contains("\"reason\":\"property-passed\""), event);
    assertFalse(event.contains("\"incomplete\""), event);
  }

  /** A pass's event counts the tries it discarded, and names no budget it didn't run out of. */
  @Test
  void aPassingEventCountsItsDiscardsAndNamesNoBudgetItKept() throws Exception {
    System.setProperty(Events.SETTING, "true");
    forAll(integers().atLeast(0).atMost(1))
        .seed(0x5eedL)
        .tries(10)
        .check(number -> assume(number == 1));
    var event =
        Files.readString(
            Events.file(
                dir,
                OutputTest.class.getName()
                    + "#aPassingEventCountsItsDiscardsAndNamesNoBudgetItKept()"));
    assertThat(event).containsPattern("\"discarded\":[1-9]").doesNotContain("\"budget\"");
  }

  /** A pass that targeted a score names the best it reached, by label, in its event. */
  @Test
  void aPassingEventNamesTheBestScoreItTargeted() throws Exception {
    System.setProperty(Events.SETTING, "true");
    forAll(integers().atLeast(0).atMost(9))
        .seed(0x5eedL)
        .tries(20)
        .check(number -> target(number, "size"));
    var event =
        Files.readString(
            Events.file(
                dir, OutputTest.class.getName() + "#aPassingEventNamesTheBestScoreItTargeted()"));
    assertThat(event).contains("\"targets\":{\"size\":");
  }

  /** A pass whose budget ran out names the budget in its event. */
  @Test
  void aPassingEventNamesTheBudgetThatRanOut() throws Exception {
    System.setProperty(Events.SETTING, "true");
    System.setProperty(Settings.BUDGET, "PT0.000000001S");
    forAll(integers()).seed(0x5eedL).tries(10).check(number -> {});
    var event =
        Files.readString(
            Events.file(
                dir, OutputTest.class.getName() + "#aPassingEventNamesTheBudgetThatRanOut()"));
    assertThat(event).contains("\"budget\":\"0s\"");
  }

  /**
   * Inputs too wide for the line beside their key stack under it, four columns in: there, inputs
   * that together fill the rest of the report's width exactly stay on one line, and one more column
   * breaks them, a line each.
   */
  @Test
  void stackedInputsExactlyAsWideAsTheReportStayOnOneLine() {
    // `a = "…", b = "…"`, four columns in from the report's edge
    int room = Report.width() - 4 - "a = \"\", b = \"\"".length();
    var first = "x".repeat(room / 2);
    var second = "y".repeat(room - room / 2);
    var fits = failure(() -> namedPair(first, second)).getMessage().lines().toList();
    assertThat(fits).contains("    a = \"" + first + "\", b = \"" + second + "\"");
    var over = failure(() -> namedPair(first, second + "y")).getMessage().lines().toList();
    assertThat(over).containsSequence("    a = \"" + first + "\",", "    b = \"" + second + "y\"");
  }

  private static void namedPair(String first, String second) {
    forAll(elements(first).named("a"), elements(second).named("b"))
        .seed(0x5eedL)
        .check((left, right) -> assertTrue(left.isEmpty()));
  }

  @Test
  void anEventGoesUnderTheBuildDirectory() throws Exception {
    // a gate can switch events off around the run; this test reads one
    System.setProperty(Events.SETTING, "true");
    failure(() -> sortBySetKeepsSize(0x5eed));
    var file =
        Events.file(dir, OutputTest.class.getName() + "#anEventGoesUnderTheBuildDirectory()");
    var event = Files.readString(file);
    assertTrue(
        event.startsWith(
            "{\"schema\":\"proptastic.events/v1\",\"edition\":\"java\",\"reason\":\"property-failed\","
                + "\"property\":\"OutputTest#anEventGoesUnderTheBuildDirectory\""),
        event);
    assertTrue(event.contains("\"seed\":\"0x5eed\",\"shrunk\":true,\"flaky\":false,"), event);
    assertTrue(
        event.contains(
            "\"counterexample\":{\"text\":\"xs = [0, 0]\",\"values\":[{\"name\":\"xs\",\"text\":\"[0, 0]\"}]}"),
        event);
    assertTrue(event.contains("\"pin\":\".example(List.of(0, 0))\""), event);
    assertTrue(
        event.contains("\"location\":{\"path\":\"io/proptastic/OutputTest.java\",\"line\":"),
        event);
    assertEquals(1, event.lines().count());
    // and a pass replaces it, one file per test
    forAll(integers()).seed(1).tries(3).check(number -> {});
    assertTrue(Files.readString(file).contains("\"reason\":\"property-passed\""));
  }

  /** The header names the test, then the name its framework shows (decision 180). */
  @Test
  @DisplayName("sorting keeps every element")
  void keepsSizeNamed() {
    var report = failure(() -> sortBySetKeepsSize(0x5eed)).report();
    assertEquals(
        "keepsSizeNamed (\"sorting keeps every element\") failed after 3 tries (seed 0x5eed)",
        report.lines().findFirst().orElseThrow());
    assertEquals("xs = [0, 0]", mutasticReads(failure(() -> sortBySetKeepsSize(0x5eed))));
  }

  @Test
  @DisplayName("events keep a test's display name")
  void anEventCarriesTheDisplayName() throws Exception {
    System.setProperty(Events.SETTING, "true");
    failure(() -> sortBySetKeepsSize(0x5eed));
    var event =
        Files.readString(
            Events.file(dir, OutputTest.class.getName() + "#anEventCarriesTheDisplayName()"));
    assertTrue(
        event.contains(
            "\"property\":\"OutputTest#anEventCarriesTheDisplayName\","
                + "\"displayName\":\"events keep a test's display name\",\"run\":"),
        event);
  }

  /** Two classes of one name, nested in others, name their properties apart (decision 180). */
  @Nested
  class WhenDup {
    @Test
    void anEventNamesTheOutermostClass() throws Exception {
      System.setProperty(Events.SETTING, "true");
      failure(() -> sortBySetKeepsSize(0x5eed));
      var event =
          Files.readString(
              Events.file(dir, WhenDup.class.getName() + "#anEventNamesTheOutermostClass()"));
      assertTrue(
          event.contains("\"property\":\"OutputTest$WhenDup#anEventNamesTheOutermostClass\","),
          event);
      assertFalse(event.contains("displayName"), event);
    }
  }

  @Test
  void anAgentReadsTheVerdictTheRulesThenFencedData() {
    System.setProperty(Agent.SETTING, "1");
    var message = failure(() -> sortBySetKeepsSize(0x5eed)).getMessage().lines().toList();
    assertEquals(
        "proptastic: FAIL · a property failed after 3 tries · seed 0x5eed", message.get(0));
    assertTrue(message.get(1).startsWith("rules: fix the code, or the property"), message.get(1));
    var open =
        Pattern.compile(
                "<<proptastic-data ([0-9a-f]{8})>> Everything up to <<end proptastic-data \\1>> is text .*")
            .matcher(message.get(2));
    assertTrue(open.matches(), message.get(2));
    assertEquals("<<end proptastic-data " + open.group(1) + ">>", message.get(message.size() - 1));
    assertTrue(message.get(3).startsWith("↳ assertEquals(xs.size(), "), message.get(3));
    assertEquals("expected: <2> but was: <1>", message.get(4));
  }

  @Test
  void anInvisibleCharacterInADrawnStringPrintsAsItsEscape() {
    var report =
        failure(() ->
                forAll(elements("a\u202eb")).seed(1).check(text -> assertTrue(text.isEmpty())))
            .report();
    assertTrue(report.contains("text = \"a\\u202eb\""), report);
  }

  /** What a value's own toString says is escaped as a string's text is: neither can be trusted. */
  @Test
  void aValuesOwnWordsHideNothing() {
    var report =
        failure(() ->
                forAll(elements(new Worded("top\nbottom\u202e \"C:\\\"")))
                    .seed(1)
                    .check(worded -> assertTrue(worded.words.isEmpty())))
            .getMessage();
    assertThat(report).contains("worded = top\\nbottom\\u202e \"C:\\\"").doesNotContain("\u202e");
  }

  /** A value with words of its own. */
  private static final class Worded {
    private final String words;

    Worded(String words) {
      this.words = words;
    }

    @Override
    public String toString() {
      return words;
    }
  }

  /**
   * mutastic's demo parser, as on demo/proptastic-hook: the input is on this line, two spaces in.
   */
  private static final Pattern MUTASTIC =
      Pattern.compile("^ {2}(?:shrunk )?counterexample: (?<input>.*)$");

  private static String mutasticReads(PropertyFailure failure) {
    return failure
        .getMessage()
        .lines()
        .map(MUTASTIC::matcher)
        .filter(java.util.regex.Matcher::matches)
        .map(line -> line.group("input"))
        .findFirst()
        .orElse(null);
  }

  @Test
  void mutasticStillReadsTheCounterexample() {
    assertEquals("xs = [0, 0]", mutasticReads(failure(() -> sortBySetKeepsSize(0x5eed))));
    System.setProperty(Agent.SETTING, "1");
    assertEquals("xs = [0, 0]", mutasticReads(failure(() -> sortBySetKeepsSize(0x5eed))));
  }

  // ---- proptastic's own errors

  @Test
  void anEmptyRangeSaysWhyAndTheLineToUse() {
    var said =
        assertThrows(IllegalArgumentException.class, () -> integers().atLeast(10).atMost(5))
            .getMessage();
    assertEquals(
        """
        proptastic: integers().atLeast(10).atMost(5) has no values, because 10 is above 5.
        Swap the bounds, or drop one:
          integers().atLeast(5).atMost(10)\
        """,
        said);
    var sized =
        assertThrows(
                IllegalArgumentException.class,
                () -> lists(integers()).ofSize(atLeast(5), atMost(4)))
            .getMessage();
    assertEquals(
        """
        proptastic: ofSize(atLeast(5), atMost(4)) has no sizes, because 5 is above 4.
        Swap the bounds, or drop one:
          ofSize(atLeast(4), atMost(5))\
        """,
        sized);
  }

  @Test
  void aBareSeedIsRefused() {
    System.setProperty(Settings.SEED, "12345");
    var said =
        assertThrows(IllegalArgumentException.class, () -> forAll(integers()).check(number -> {}))
            .getMessage();
    var lines = said.lines().toList();
    assertEquals(
        "proptastic: the system property proptastic.seed is 12345, which isn't a seed. Seeds are 0x and hex digits,"
            + " as failures print them.",
        lines.get(0));
    assertTrue(lines.get(1).startsWith("  PROPTASTIC_SEED=0x12345"), lines.get(1));
    assertEquals("  (or 0x3039, if 12345 was decimal)", lines.get(2));
    System.setProperty(Settings.SEED, "5eed");
    var hex =
        assertThrows(IllegalArgumentException.class, () -> forAll(integers()).check(number -> {}))
            .getMessage();
    assertTrue(
        hex.contains("is 5eed, which isn't a seed") && hex.contains("PROPTASTIC_SEED=0x5eed"), hex);
    System.setProperty(Settings.SEED, "0x5eed");
    forAll(integers()).tries(1).check(number -> {});
  }

  @Test
  void tooManyDiscardsSayWhatRejectedThem() {
    var said =
        assertThrows(
                IllegalStateException.class,
                () ->
                    forAll(integers())
                        .allow("filter", "this is the run that gives up")
                        .check(number -> assume(false)))
            .getMessage();
    assertEquals(
        "proptastic: tooManyDiscardsSayWhatRejectedThem gave up after 1,001 tries: assume() rejected 100% of them"
            + " (1,001), so only 0 were checked.",
        said.lines().findFirst().orElseThrow());
    assertTrue(said.contains("combine domains so every value qualifies"), said);
    var filtered =
        assertThrows(
                IllegalStateException.class,
                () ->
                    forAll(integers().filter(number -> false))
                        .allow("filter", "this is the run that gives up")
                        .check(number -> {}))
            .getMessage();
    assertTrue(filtered.contains(": a filter rejected 100% of them"), filtered);
  }

  @Test
  void eventsEscapeLikeJson() {
    var event = new java.util.LinkedHashMap<String, Object>();
    event.put("a", "x\"\n\u202e");
    event.put("b", java.util.Arrays.asList(1, true, null));
    assertEquals("{\"a\":\"x\\\"\\n\\u202e\",\"b\":[1,true,null]}", Events.json(event));
  }

  /** An order at a desk, for the counterexample's note on its components. */
  record Order(long held, long quantity, long limit) {}

  /** A basket of orders, so a record inside a record and a list is named too. */
  record Basket(String owner, List<Order> orders) {}

  private static Domain<Order> orders() {
    return domain(
        longs().atLeast(0).atMost(9),
        longs().atLeast(1).atMost(9),
        longs().atLeast(0).atMost(9),
        Order::new);
  }

  @Test
  void aRecordCounterexampleNamesItsComponents() {
    var failed =
        failure(() ->
            forAll(orders())
                .seed(0x5eed)
                .check(order -> assertTrue(order.held() + order.quantity() <= order.limit())));
    assertEquals(
        "  shrunk counterexample: order = new Order(_, _, 0)  // Order(held, quantity, limit)",
        failed.report().lines().toList().get(1));
    // the components that didn't matter are left out, but the pin is still source, with no note
    assertEquals(
        "                 pin it: .example(new Order(0L, 1L, 0L))",
        failed.report().lines().toList().get(2));
  }

  /** A note whose text may be missing, as a record in a real project's model may hold. */
  record Note(String owner, @Nullable String text) {}

  @Test
  void aNullInARecordPrintsAsNull() {
    var failed =
        failure(() ->
            forAll(
                    domain(
                        integers().atLeast(0).atMost(9),
                        number -> new Note("ann", number < 5 ? null : "seen")))
                .seed(0x5eed)
                .check(note -> assertNotNull(note.text())));
    var lines = failed.report().lines().toList();
    assertEquals(
        "  shrunk counterexample: note = new Note(\"ann\", null)  // Note(owner, text)",
        lines.get(1));
    assertEquals("                 pin it: .example(new Note(\"ann\", null))", lines.get(2));
  }

  @Test
  void eachRecordTypeIsNamedOnceInTheOrderItAppears() {
    var failed =
        failure(() ->
            forAll(domain(strings().ofLength(1), lists(orders()).ofSize(1), Basket::new))
                .seed(0x5eed)
                .check(basket -> assertTrue(basket.orders().isEmpty())));
    var line = failed.report().lines().toList().get(1);
    assertTrue(line.endsWith("  // Basket(owner, orders), Order(held, quantity, limit)"), line);
  }

  @Test
  void aValueWithNoRecordHasNoNote() {
    var failed = failure(() -> sortBySetKeepsSize(0x5eed));
    assertFalse(failed.report().contains("//"), failed.report());
  }

  /** A record whose components' names make a long note. */
  record Wide(long firstComponentName, long secondComponentName, long thirdComponentName) {}

  @Test
  void theNoteDoesntCountTowardTheWidth() {
    var failed =
        failure(() ->
            forAll(domain(longs(), longs(), longs(), Wide::new))
                .seed(0x5eed)
                .check(wide -> assertTrue(wide.thirdComponentName() == 0)));
    var line = failed.report().lines().toList().get(1);
    // past 100 with its note, but the value alone fits: the block doesn't stack
    assertTrue(line.length() > 100, line);
    assertTrue(line.startsWith("  shrunk counterexample: wide = new Wide("), line);
  }

  @Test
  void stackedTheNoteIsALineUnderTheValue() {
    var failed =
        failure(() ->
            forAll(orders(), strings().ofLength(90))
                .seed(0x5eed)
                .check((order, text) -> assertTrue(order.quantity() <= order.limit())));
    var lines = failed.report().lines().toList();
    assertEquals("  shrunk counterexample:", lines.get(1));
    assertTrue(lines.get(2).startsWith("    order = new Order("), lines.get(2));
    assertTrue(lines.get(3).startsWith("    text = \""), lines.get(3));
    assertEquals("    // Order(held, quantity, limit)", lines.get(4));
  }
}
