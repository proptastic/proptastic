package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.core.Json;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** proptastic-rs's summary, format and overridden tests, the same words for the same report. */
class SummaryTest {
  private static final String ON_AN_EXAMPLE =
      "{\"schema\":\"proptastic.events/v1\",\"edition\":\"java\",\"reason\":\"property-failed\","
          + "\"property\":\"CartTest#totals\",\"run\":\"6bc3ab779dec2ae6\","
          + "\"started\":\"2026-12-03T03:56:14.945Z\",\"example\":2,\"shrunk\":false,"
          + "\"flaky\":true,\"counterexample\":{\"text\":\"cart = []\",\"values\":[]},"
          + "\"assertion\":\"expected: <0>\\nbut was: <1>\",\"rendered\":\"\"}";

  private static final Summary PLAIN = new Summary(false, false, Spelling.CLI);

  private static Report failing(String id, String line) {
    var report = new Report();
    report.sort(id, Optional.of(Event.parse(line)));
    return report;
  }

  @Test
  void aPinnedExampleFailingIsSaidWithARerunByItsId() {
    var report = failing("shop.CartTest#totals()", ON_AN_EXAMPLE);
    report.ran = "./gradlew test --rerun";
    var text = PLAIN.render(report);
    assertThat(text)
        .contains(
            """
              ✗ CartTest#totals  example 2 failed · flaky: it passed when run again
                expected: <0>
                but was: <1>

                rerun: proptastic run --only='shop.CartTest#totals()'
            """)
        .contains(" Next: proptastic run --only='shop.CartTest#totals()'\n");
  }

  @Test
  void aFailureWithNeitherIdNorExampleIsSaidToHaveFailed() {
    var bare =
        ON_AN_EXAMPLE
            .replace("\"example\":2,", "")
            .replace("\"assertion\":\"expected: <0>\\nbut was: <1>\"", "\"assertion\":null");
    assertThat(PLAIN.render(failing("CartTest#totals()", bare)))
        .contains("  ✗ CartTest#totals  failed · flaky");
  }

  @Test
  void nothingFoundSaysNoneRanWithThePropertiesMissingAndRegistersNothing() {
    var report = new Report();
    report.missing.addAll(List.of("A#b()", "A#c()"));
    report.ran = "gradle test";
    report.registered = Optional.of(0L);
    assertThat(PLAIN.render(report))
        .isEqualTo(
            " Properties  none ran\n        Ran  gradle test\n\n ! didn't run: A#b() and A#c()."
                + " The manifest has them, but the build ran no test by those names: if they're"
                + " gone or renamed, delete the manifest, properties.json, and run again to"
                + " register the properties afresh.\n");
  }

  @Test
  void aCountHasItsThousandsSeparatedAndOneIsSingular() {
    assertThat(Text.thousands(0)).isEqualTo("0");
    assertThat(Text.thousands(999)).isEqualTo("999");
    assertThat(Text.thousands(1000)).isEqualTo("1,000");
    assertThat(Text.thousands(2_100_000)).isEqualTo("2,100,000");
    assertThat(Text.thousands(-1)).isEqualTo("18,446,744,073,709,551,615");
    assertThat(Text.counted(1000, "try", "tries")).isEqualTo("1,000 tries");
    assertThat(Text.counted(1, "try", "tries")).isEqualTo("1 try");
    assertThat(Text.counted(0, "try", "tries")).isEqualTo("0 tries");
  }

  @Test
  void aPassesLineIsLeftOutWhenConciseAndColourIsAsked() {
    var report = new Report();
    report.sort(
        "A#b()",
        Optional.of(
            Event.parse(
                "{\"schema\":\"proptastic.events/v1\",\"edition\":\"java\","
                    + "\"reason\":\"property-passed\",\"property\":\"A#b\",\"run\":\"1\","
                    + "\"started\":\"2026-12-03T03:56:14.945Z\",\"tries\":100,\"discarded\":3,"
                    + "\"seed\":\"0x1\",\"corpus\":0,\"profile\":\"local\",\"statistics\":{},"
                    + "\"durationMs\":26}")));
    report.ran = "x";
    report.added.add("A#c()");
    assertThat(new Summary(false, true, Spelling.CLI).render(report))
        .isEqualTo(
            " Properties  ✓ 1 passed (1)\n        Ran  x\n\nregistered 1 new property: A#c()\n");
    assertThat(new Summary(true, false, Spelling.CLI).render(report))
        .startsWith(" \u001b[32m✓\u001b[0m A#b  100 tries · 3 discarded · seed 0x1\n");
  }

  /**
   * A pass with a {@code require} label it couldn't tell is said on its line, in a {@code !} line
   * with how sure it got, as an agent's note, and on {@code run-finished} (decision 107).
   */
  @Test
  void anIncompleteLabelIsSaidEveryWayARunAnswers() {
    var report = new Report();
    report.sort(
        "A#b()",
        Optional.of(
            Event.parse(
                "{\"schema\":\"proptastic.events/v1\",\"edition\":\"java\","
                    + "\"reason\":\"property-passed\",\"property\":\"A#b\",\"run\":\"1\","
                    + "\"started\":\"2026-12-03T03:56:14.945Z\",\"tries\":6400,\"discarded\":0,"
                    + "\"seed\":\"0x1\",\"corpus\":0,\"profile\":\"local\","
                    + "\"statistics\":{\"x\":480},\"durationMs\":26,\"incomplete\":[{\"label\":\"x\","
                    + "\"held\":480,\"tries\":6400,\"needs\":10.0,\"leans\":\"tooRare\","
                    + "\"chance\":4.7E-4,\"certainty\":1.0E-9}]}")));
    report.ran = "x";
    var note =
        "incomplete: A#b's \"x\" in 480 of 6,400 tries (7.5%), needs 10%: too rare, wrong at most"
            + " 1 time in 2,100; a call needs 1 in 1,000,000,000";
    assertThat(PLAIN.render(report))
        .startsWith(" ✓ A#b  6,400 tries · seed 0x1 · incomplete: \"x\"\n")
        .contains("\n ! " + note + "\n");
    assertThat(new Formats(Spelling.CLI).agent(report, "0badc0de"))
        .isEqualTo(
            "proptastic: PASS · 0 failed, 1 passed of 1 property\nnote: " + note + "\nran: x\n");
    assertThat(Formats.finished(report, 0)).containsEntry("incomplete", List.of("A#b()"));
  }

  /**
   * A property that failed with no counterexample is a failure every way a run answers, its message
   * whole, and never one that didn't run (decision 218).
   */
  @Test
  void aFailureWithNoCounterexampleIsSaidEveryWayARunAnswers() {
    var report =
        failing(
            "SortTest#evens()", EventTest.text(Fixtures.dir("events/failed-a-health-check.json")));
    report.ran = "./gradlew test";
    assertThat(report.missing).isEmpty();
    var rerun = "PROPTASTIC_SEED=0x5eed ./gradlew test --tests 'SortTest.evens'";
    assertThat(PLAIN.render(report))
        .contains(
            """
              ✗ SortTest#evens  failed with no counterexample
                evens failed a health check (seed 0x5eed)
                  filter: 91 of the first 100 tries were discarded, over 3 in 4
            """)
        .contains(" Next: " + rerun + "\n")
        .contains(" Properties  ✗ 1 failed (1)\n");
    assertThat(new Formats(Spelling.CLI).agent(report, "0badc0de"))
        .startsWith("proptastic: FAIL · 1 failed, 0 passed of 1 property\nran: ./gradlew test\n")
        .contains(
            """

            1. failed SortTest#evens(): no counterexample
               message: evens failed a health check (seed 0x5eed)
                   filter: 91 of the first 100 tries were discarded, over 3 in 4
            """)
        .contains(
            "   reproduce: "
                + rerun
                + "\n   done when: proptastic run --only='SortTest#evens()' passes\n")
        .doesNotContain("propose");
    assertThat(Formats.finished(report, 1))
        .containsEntry("failed", 1)
        .containsEntry("missing", List.of())
        .containsEntry("inconclusive", List.of("SortTest#evens()"));
    assertThat(report.printed()).startsWith("evens failed a health check");
  }

  /** Beside a counterexample it comes second, and the counterexample is the one to run next. */
  @Test
  void aCounterexampleComesBeforeAFailureWithNone() {
    var report =
        failing(
            "SortTest#evens()", EventTest.text(Fixtures.dir("events/failed-a-health-check.json")));
    report.sort("shop.CartTest#totals()", Optional.of(Event.parse(ON_AN_EXAMPLE)));
    var text = PLAIN.render(report);
    assertThat(text.indexOf("CartTest#totals")).isLessThan(text.indexOf("SortTest#evens"));
    assertThat(text)
        .contains(" Next: proptastic run --only='shop.CartTest#totals()'\n")
        .contains("✗ 2 failed (2)");
    assertThat(new Formats(Spelling.CLI).agent(report, "0badc0de"))
        .contains("\n1. failed shop.CartTest#totals()", "\n2. failed SortTest#evens(): ");
  }

  /** One that gave up has no rerun line in its message, so its card ends in the event's. */
  @Test
  void aMessageWithNoRerunLineHasTheEventsUnderIt() {
    var line = EventTest.text(Fixtures.dir("events/failed-a-health-check.json"));
    var gaveUp = line.replaceFirst("\"rendered\":\".*\"", "\"rendered\":\"evens gave up\"");
    var rerun = "    rerun: PROPTASTIC_SEED=0x5eed ./gradlew test --tests 'SortTest.evens'\n";
    assertThat(PLAIN.render(failing("SortTest#evens()", gaveUp)))
        .contains("    evens gave up\n\n" + rerun);
    // a message that has the line isn't given it twice
    assertThat(PLAIN.render(failing("SortTest#evens()", line))).doesNotContain("\n\n" + rerun);
  }

  @Test
  void aFailureWithNoCounterexampleAndNoRerunLineIsRunByItsId() {
    var line =
        EventTest.text(Fixtures.dir("events/failed-a-health-check.json"))
            .replaceFirst("\"rerun\":\"[^\"]*\"", "\"rerun\":null");
    var report = failing("SortTest#evens()", line);
    var only = "proptastic run --only='SortTest#evens()'";
    assertThat(PLAIN.render(report)).contains(" Next: " + only + "\n");
    assertThat(new Formats(Spelling.CLI).agent(report, "0badc0de"))
        .contains("   reproduce: " + only + "\n");
  }

  @Test
  void anAgentReadsWhatToRunAsTheBuildSpellsIt() {
    var report =
        failing(
            "shop.CartTest#totals()",
            ON_AN_EXAMPLE.replace("\"example\":2,", "\"id\":\"c00000001\","));
    report.ran = "./gradlew proptasticRun";
    report.missing.add("A#b()");
    var gradle = new Spelling("./gradlew proptastic", Spelling.Style.TASK, "");
    assertThat(new Formats(gradle).agent(report, "0badc0de"))
        .contains("note: didn't run, though the manifest has them: A#b()\n")
        .contains(
            "   done when: ./gradlew proptasticRun -Pproptastic.only='shop.CartTest#totals()'"
                + " passes\n")
        .contains(
            "   or propose: ./gradlew proptasticExample -Pproptastic.id=c00000001"
                + " -Pproptastic.propose"
                + " -Pproptastic.reason=\"<why this input belongs in the spec>\"\n");
  }

  @Test
  void aPassForAnAgentIsTheVerdictAloneWithNoRulesOrFence() {
    var report = new Report();
    report.ran = "./gradlew test --rerun";
    assertThat(new Formats(Spelling.CLI).agent(report, "0badc0de"))
        .isEqualTo(
            "proptastic: PASS · 0 failed, 0 passed of 0 properties\nran: ./gradlew test --rerun\n");
  }

  @Test
  void jsonlStartsAndFinishesAroundTheEvents() {
    var report = failing("A#b()", ON_AN_EXAMPLE);
    report.ran = "./mvnw test";
    report.project = "/work";
    report.host = "maven";
    report.chosen.add("A#b()");
    report.warnings.add("a warning");
    var lines = Formats.jsonl(report, 1).lines().map(Json::read).toList();
    assertThat(lines).hasSize(3);
    assertThat(lines.get(0))
        .isEqualTo(
            Map.of(
                "schema", "proptastic.events/v1",
                "reason", "run-started",
                "edition", "java",
                "project", "/work",
                "host", "maven",
                "command", "./mvnw test",
                "chosen", List.of("A#b()")));
    assertThat(Values.text(Values.at(lines.get(1), "reason"))).isEqualTo("property-failed");
    assertThat(Formats.jsonl(report, 1).lines().skip(2).findFirst())
        .contains(
            "{\"schema\":\"proptastic.events/v1\",\"reason\":\"run-finished\",\"edition\":\"java\","
                + "\"passed\":0,\"failed\":1,\"missing\":[],\"registered\":null,\"overridden\":[],"
                + "\"warnings\":[\"a warning\"],\"reports\":[],\"durationMs\":0,\"exitCode\":1}");
    var first = new Report();
    first.registered = Optional.of(0L);
    assertThat(Formats.started(first)).containsEntry("chosen", Optional.empty());
  }

  @Test
  void aTokenIsEightHexDigitsTheDataDoesntHold() {
    var token = Formats.token("");
    assertThat(token).hasSize(8).matches("[0-9a-f]{8}");
    assertThat(Formats.token(token)).isNotEqualTo(token);
  }
}
