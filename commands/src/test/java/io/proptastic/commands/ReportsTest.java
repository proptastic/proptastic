package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.proptastic.core.Json;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * proptastic-rs's report tests: what's asked for, what changed, and the page and the SARIF made
 * from the JSON report the CLI wrote on proptastic's {@code sample-maven}.
 */
class ReportsTest {
  private static Options reports(String... values) {
    return Options.of(Map.of("report", List.of(values)));
  }

  private static Object golden() {
    return Json.read(EventTest.text(Fixtures.dir("report/report.json")).strip());
  }

  @Test
  void theJsonAndHtmlAreTheDefaultAndNoneWritesNothing() {
    assertThat(Reports.asked(reports()))
        .extracting(Reports.Asked::kind)
        .containsExactly("json", "html");
    assertThat(Reports.asked(reports("sarif", "json")))
        .extracting(Reports.Asked::kind)
        .containsExactly("sarif", "json");
    assertThat(Reports.asked(reports("json:out/r.json")))
        .containsExactly(new Reports.Asked("json", Optional.of(Path.of("out/r.json"))));
    assertThat(Reports.asked(reports("json", "none"))).isEmpty();
    assertThatThrownBy(() -> Reports.asked(reports("xml")))
        .hasMessage("--report takes json, html, sarif or none, not xml");
  }

  @Test
  void aFileIsShownFromWhereTheCommandRuns(@TempDir Path here) {
    assertThat(Reports.shown(here, here)).isEqualTo(".");
    assertThat(Reports.shown(here.resolve("x/report.json"), here)).isEqualTo("x/report.json");
    assertThat(Reports.shown(Path.of("/elsewhere/r.json"), here)).isEqualTo("/elsewhere/r.json");
  }

  @Test
  void thePageSaysEachFailureFirstWithItsInputPinAndRerun() {
    var page = Html.page(golden());
    assertThat(page).startsWith("<!doctype html>\n").contains("@font-face");
    assertThat(page.indexOf("<h2>Failed</h2>")).isLessThan(page.indexOf("<h2>The rest</h2>"));
    assertThat(page)
        .contains(
            "SurefireProperties#aFailurePrintsMavensRerunLine</h3>",
            "<pre>xs = [0, 0]</pre>",
            "<code>.example(List.of(0, 0))</code>",
            "<code>ca1714346</code>",
            "<dt>Newly failing</dt><dd>none</dd>",
            "0 of 100 tries failed, so under 3% of inputs drawn this way fail it (95% confidence)",
            "<dt>forAll</dt><dd><code>com/example/SurefireProperties.java:22</code></dd>",
            "<dt>Duration</dt><dd>1.7s</dd>")
        .doesNotContain("<script");
  }

  @Test
  void whatTheRunPrintedIsEscapedAsText() {
    assertThat(Html.escaped("<b>\"a\" & 'b'</b>"))
        .isEqualTo("&lt;b&gt;&quot;a&quot; &amp; &#39;b&#39;&lt;/b&gt;");
  }

  @Test
  void aShareIsRoundedUpToTwoFiguresAsTheLibraryDoes() {
    assertThat(Html.percent(0.029_513_049_607_039_93)).isEqualTo("3");
    assertThat(Html.percent(0.000_299_4)).isEqualTo("0.03");
    assertThat(Html.percent(0.1)).isEqualTo("10");
    assertThat(Html.percent(0.0951)).isEqualTo("9.6");
    assertThat(Html.percent(1.0)).isEqualTo("100");
    assertThat(Html.fixed(1.25, 1)).as("a tie to the even digit").isEqualTo("1.2");
  }

  @Test
  void sarifPutsEachCounterexampleAtItsForAll() {
    var document = Sarif.document(golden());
    var run = Values.list(document.get("runs")).get(0);
    assertThat(document).containsEntry("version", "2.1.0");
    var results = Values.list(Values.at(run, "results"));
    assertThat(results).hasSize(1);
    var result = results.get(0);
    assertThat(Values.text(Values.at(result, "level"))).isEqualTo("error");
    assertThat(Values.text(Values.at(Values.at(result, "partialFingerprints"), Sarif.FINGERPRINT)))
        .isEqualTo("ca1714346");
    var location =
        Values.at(Values.list(Values.at(result, "locations")).get(0), "physicalLocation");
    assertThat(Values.text(Values.at(Values.at(location, "artifactLocation"), "uri")))
        .isEqualTo("com/example/SurefireProperties.java");
    assertThat(Values.at(Values.at(location, "region"), "startLine")).isEqualTo(22L);
    assertThat(Values.text(Values.at(Values.at(result, "message"), "text")))
        .startsWith(
            "SurefireProperties#aFailurePrintsMavensRerunLine has a counterexample: xs = [0, 0]."
                + " expected: <2> but was: <1>. Pin it: .example(List.of(0, 0)). Rerun: proptastic"
                + " run");
    var base = Values.at(Values.at(run, "originalUriBaseIds"), "%SRCROOT%");
    assertThat(Values.text(Values.at(base, "uri"))).isEqualTo("file:///work/sample-maven/");
  }

  /** A property that failed with no counterexample, as the report has it (decision 218). */
  private static Object ended() {
    var event = EventTest.text(Fixtures.dir("events/failed-a-health-check.json")).strip();
    return Json.read(
        "{\"project\":\"/work/shop\",\"properties\":[{\"id\":\"SortTest#evens()\","
            + "\"name\":\"SortTest#evens\",\"module\":\".\",\"task\":\"test\",\"at\":null,"
            + "\"verdict\":\"failed\",\"event\":"
            + event
            + ",\"counterexample\":null,\"corpus\":0}]}");
  }

  @Test
  void sarifPutsAFailureWithNoCounterexampleUnderARuleOfItsOwn() {
    var run = Values.list(Sarif.document(ended()).get("runs")).get(0);
    var rules = Values.list(Values.at(Values.at(Values.at(run, "tool"), "driver"), "rules"));
    assertThat(rules).hasSize(2);
    var result = Values.list(Values.at(run, "results")).get(0);
    assertThat(Values.text(Values.at(result, "ruleId")))
        .isEqualTo(Sarif.NO_COUNTEREXAMPLE)
        .isEqualTo(Values.text(Values.at(rules.get(1), "id")));
    assertThat(Values.plain(Values.at(result, "ruleIndex"))).hasToString("1");
    assertThat(Values.text(Values.at(Values.at(result, "message"), "text")))
        .startsWith("SortTest#evens failed with no counterexample: evens failed a health check");
    assertThat(Values.text(Values.at(Values.at(result, "partialFingerprints"), Sarif.FINGERPRINT)))
        .isEqualTo("SortTest#evens()");
    var golden = Values.list(Sarif.document(golden()).get("runs")).get(0);
    assertThat(Values.list(Values.at(Values.at(Values.at(golden, "tool"), "driver"), "rules")))
        .as("listed only when a run has one")
        .hasSize(1);
  }

  @Test
  void thePageSaysAFailureWithNoCounterexampleWhole() {
    assertThat(Html.page(ended()))
        .contains("with no counterexample", "9 tries, seed ", "failed a health check")
        .doesNotContain("its saved counterexample failed again");
  }

  @Test
  void eachKindAskedForIsWrittenWhereItWasAskedAndSaysWhatChanged(@TempDir Path project)
      throws Exception {
    var files = project.resolve("build/proptastic");
    var module = new Module(project, files);
    var report = new Report();
    report.project = project.toString();
    report.host = "gradle";
    report.ran = "./gradlew test";
    report.started = "2026-12-04T10:00:00.000Z";
    var fixture = Fixtures.dir("cli/sample-maven/first");
    var manifest = Manifest.read(fixture).orElseThrow();
    var after = manifest.properties().stream().map(each -> new Module.Known(module, each)).toList();
    for (var property : manifest.properties()) {
      report.sort(property.id(), Event.read(fixture, property.id()));
    }
    var options = reports("json", "html", "sarif:out/r.sarif");
    var sources = new Reports.Sources("run", options, after, files, project, "1.0.0");
    Reports.write(Reports.asked(options), report, sources, 1);
    assertThat(report.reports)
        .containsExactly(
            "build/proptastic/report/report.json",
            "build/proptastic/report/index.html",
            "out/r.sarif");
    var written = Files.readString(files.resolve("report/report.json"));
    assertThat(written)
        .startsWith("{\n  \"schema\": \"proptastic.report/v1\",\n  \"edition\": \"java\",\n");
    var json = Json.read(written.strip());
    assertThat(Values.at(json, "changes")).isNull();
    assertThat(Values.at(Values.at(json, "totals"), "failed")).isEqualTo(1L);
    var properties = Values.list(Values.at(json, "properties"));
    assertThat(properties).hasSize(5);
    assertThat(Values.text(Values.at(properties.get(3), "verdict"))).isEqualTo("failed");
    assertThat(Values.at(properties.get(3), "event"))
        .as("the event as the library wrote it, its keys in its order")
        .isEqualTo(Json.read(EventTest.text(Event.file(fixture, FAILING)).strip()));
    var fixed = new Report();
    fixed.project = project.toString();
    fixed.sort(
        FAILING,
        Optional.of(
            Event.parse(
                EventTest.text(
                    Event.file(
                        Fixtures.dir("cli/sample-maven/first"),
                        "com.example.ListsProperties#reversesTwice()")))));
    Reports.write(Reports.asked(reports("json")), fixed, sources, 0);
    var changes =
        Values.at(
            Json.read(Files.readString(files.resolve("report/report.json")).strip()), "changes");
    assertThat(Values.list(Values.at(changes, "fixed"))).isEqualTo(List.of(FAILING));
  }

  private static final String FAILING =
      "com.example.SurefireProperties#aFailurePrintsMavensRerunLine()";

  @Test
  void aReportThatCantBeWrittenIsAWarning(@TempDir Path project) throws Exception {
    Files.writeString(project.resolve("in-the-way"), "");
    var report = new Report();
    var options = reports("json:in-the-way/r.json");
    var sources = new Reports.Sources("run", options, List.of(), project, project, "1.0.0");
    Reports.write(Reports.asked(options), report, sources, 0);
    assertThat(report.reports).isEmpty();
    assertThat(report.warnings).singleElement().asString().startsWith("couldn't write the report ");
  }
}
