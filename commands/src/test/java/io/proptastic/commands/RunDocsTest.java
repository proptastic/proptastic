package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * What {@code run} prints, held to proptastic-rs's {@code docs/run.md}, whose outputs were captured
 * from real runs of the CLI: the same files the CLI read, from its {@code tests/fixtures}, written
 * with the CLI's spelling, print the same summary byte for byte.
 */
class RunDocsTest {
  private static final List<String> GRADLE_REPORTS =
      List.of("build/proptastic/report/report.json", "build/proptastic/report/index.html");
  private static final List<String> MAVEN_REPORTS =
      List.of("target/proptastic/report/report.json", "target/proptastic/report/index.html");
  private static final String FAILING =
      "com.example.SurefireProperties#aFailurePrintsMavensRerunLine()";

  /**
   * The report of a run that left the files {@code fixture} has, of the properties {@code chosen}
   * by id, every one in the manifest when none, as the CLI makes it.
   */
  private static Report report(String fixture, String ran, List<String> reports, String... chosen) {
    var files = Fixtures.dir("cli/" + fixture);
    var manifest = Manifest.read(files).orElseThrow();
    var report = new Report();
    report.ran = ran;
    report.reports.addAll(reports);
    for (var property : manifest.properties()) {
      if (chosen.length == 0 || List.of(chosen).contains(property.id())) {
        report.sort(property.id(), Event.read(files, property.id()));
      }
    }
    return report;
  }

  private static String summary(Report report) {
    return new Summary(false, false, Spelling.CLI).render(report);
  }

  @Test
  void theFirstRunRegistersTheProperties() {
    var report = report("quickstart/first", "./gradlew test --rerun", GRADLE_REPORTS);
    report.registered = Optional.of(1L);
    assertThat(summary(report)).isEqualTo(documented("first"));
  }

  @Test
  void aRerunFailsOnItsSavedCounterexample() {
    var ran = "./gradlew test --rerun --tests SortTest.sortKeepsSize";
    assertThat(summary(report("quickstart/rerun", ran, GRADLE_REPORTS)))
        .isEqualTo(documented("rerun"));
  }

  @Test
  void aFixPasses() {
    var ran = "./gradlew test --rerun --tests SortTest.sortKeepsSize";
    assertThat(summary(report("quickstart/passes", ran, GRADLE_REPORTS)))
        .isEqualTo(documented("passes"));
  }

  @Test
  void mavensFirstRunPassesSomeAndFailsOne() {
    var report = report("sample-maven/first", "./mvnw test", MAVEN_REPORTS);
    report.registered = Optional.of(5L);
    assertThat(summary(report)).isEqualTo(documented("maven-first"));
  }

  @Test
  void mavensRerunRunsOneProperty() {
    var ran =
        "./mvnw test -Dtest='com.example.SurefireProperties#aFailurePrintsMavensRerunLine'"
            + " -Dsurefire.failIfNoSpecifiedTests=false";
    var report = report("sample-maven/rerun", ran, MAVEN_REPORTS, FAILING);
    assertThat(summary(report)).isEqualTo(documented("maven-rerun"));
  }

  @Test
  void twoPropertiesOfOneClassRunTogether() {
    var report = report("sample-maven/only", only(), MAVEN_REPORTS, lists());
    assertThat(summary(report)).isEqualTo(documented("maven-only"));
  }

  @Test
  void theBuildsOwnSettingIsSaidWhenItWins() {
    var report = report("sample-maven/override", only(), MAVEN_REPORTS, lists());
    var options = Options.of(Map.of("tries", List.of("50")));
    var manifest = Manifest.read(Fixtures.dir("cli/sample-maven/override")).orElseThrow();
    var ran = new ArrayList<Overridden.Ran>();
    for (var id : lists()) {
      ran.add(new Overridden.Ran(manifest.property(id).orElseThrow(), false));
    }
    report.overridden.addAll(Overridden.of(options, ran));
    assertThat(summary(report)).isEqualTo(documented("maven-override"));
  }

  @Test
  void anAgentReadsTheVerdictThenEachFailureFenced() {
    var report = report("sample-maven/first", "./mvnw test", MAVEN_REPORTS);
    report.registered = Optional.of(5L);
    assertThat(new Formats(Spelling.CLI).agent(report, "0badc0de"))
        .isEqualTo(documented("maven-agent"));
  }

  private static String only() {
    return "./mvnw test -Dtest='com.example.ListsProperties#reversesTwice+sortsAsTheJdkDoes'"
        + " -Dsurefire.failIfNoSpecifiedTests=false";
  }

  private static String[] lists() {
    return new String[] {
      "com.example.ListsProperties#reversesTwice()",
      "com.example.ListsProperties#sortsAsTheJdkDoes()"
    };
  }

  /** The output {@code docs/run.md} shows under {@code <!-- output: name -->}. */
  static String documented(String name) {
    return documented(Fixtures.dir("cli/run.md"), name);
  }

  static String documented(Path page, String name) {
    try {
      var text = Files.readString(page);
      var marker = "<!-- output: " + name + " -->\n```text\n";
      int start = text.indexOf(marker);
      assertThat(start).as("%s in %s", marker, page).isNotNegative();
      start += marker.length();
      return text.substring(start, text.indexOf("```\n", start));
    } catch (IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
  }
}
