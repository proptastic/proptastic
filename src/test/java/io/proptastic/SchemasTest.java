package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.networknt.schema.Error;
import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import io.proptastic.core.Events;
import io.proptastic.core.Manifest;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Setting;
import io.proptastic.core.Settings;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * What the library writes for a tool to read, the events and the manifest, is what their schemas in
 * contract/schemas describe: the CLI and mutastic read them by those schemas.
 *
 * <p>The schemas leave objects open, since new fields are how v1 grows and a reader should take a
 * file with one it doesn't know. The tests read them strictly, as mutastic's do its own: every
 * object they describe closed, and only the event reasons they describe allowed. So a field the
 * library writes that the schema doesn't name, a typo or a new field nobody described, fails here.
 */
class SchemasTest {
  static final Path EVENTS = Path.of("contract/schemas/events/v1.json");
  static final Path MANIFEST = Path.of("contract/schemas/manifest/v1.json");
  static final Path PROPOSALS = Path.of("contract/schemas/proposals/v1.json");
  static final Path REPORT = Path.of("contract/schemas/report/v1.json");

  /** The schema keywords whose values are schemas, or arrays or maps of them, closed in turn. */
  private static final Set<String> SCHEMAS = Set.of("items", "oneOf", "anyOf", "allOf", "then");

  private static final Schema STRICT_EVENTS = schema(strict(read(EVENTS)));
  private static final Schema STRICT_MANIFEST = schema(closed(read(MANIFEST)));
  private static final Schema STRICT_PROPOSALS = schema(closed(read(PROPOSALS)));
  private static final Schema STRICT_REPORT = schema(closed(read(REPORT)));

  /** A proposals file as the CLI writes it, in mutastic's shape (decision 68). */
  private static final String PROPOSALS_FILE =
      """
      # Examples proposed and waiting for a person.
      proposals:
        - id: c4f1a2b9e
          property: 'com.example.SortTest#sortKeepsSize()'
          at: 'com/example/SortTest.java:14'
          code: 'forAll(lists(integers()))'
          pin: '.example(List.of(0, 0))'
          counterexample: 'xs = [0, 0]'
          found: run
          when: '2026-12-02T21:24:13.120Z'
          seed: '0x4ccaeb5ee21ede08'
          reason: 'the empty list after a remove'
        - id: c0000000a
          property: 'com.example.CartTest#totals()'
          pin: '.seed(0x5eed)'
          counterexample: 'cart = Cart@1f'
          found: fuzz
          when: '2026-12-03T01:02:03.004Z'
          seed: '0x5eed'
          reason: 'it''s the cart with no items'
        - id: c0000000b
          property: 'com.example.SortTest#sortKeepsSize()'
          pin: '.example(List.of(0, 0))'
          counterexample: "xs = [\\n    0,\\n    0]"
          found: run
          when: '2026-12-03T01:02:03.004Z'
          seed: '0x5eed'
          reason: 'a list too wide for one line, as a \\"stacked\\" value'
      """;

  @TempDir Path dir;

  @BeforeEach
  void quietly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.DIR, dir.toString());
  }

  @AfterEach
  void asBefore() {
    System.clearProperty(Settings.REPLAY);
    System.clearProperty(Settings.DIR);
  }

  @Test
  void aPassIsAnEventTheSchemaDescribes() throws IOException {
    forAll(lists(integers())).seed(0x5eed).tries(20).check(xs -> classify(xs.isEmpty(), "empty"));
    assertThat(events()).singleElement().satisfies(SchemasTest::described);
    var howSure = event(0).get("howSure");
    assertEquals(20, howSure.get("passed").asInt());
    assertEquals("tries", howSure.get("unit").asString());
    assertEquals(1 - Math.pow(0.05, 1.0 / 20), howSure.get("bound").asDouble());
  }

  /** Each event says which run wrote it and when its property started (decision 61). */
  @Test
  void eachEventIsStampedWithItsRun() throws IOException {
    var before = Instant.now().truncatedTo(ChronoUnit.MILLIS);
    forAll(integers()).tries(3).check(number -> assertEquals(number, number));
    var event = event(0);
    assertThat(event.get("run").asString()).matches("[0-9a-f]{16}").isEqualTo(Events.RUN);
    assertThat(Instant.parse(event.get("started").asString())).isBetween(before, Instant.now());
  }

  /** Nothing drawn at random, nothing to be sure of: examples alone say no how sure. */
  @Test
  void aPassOfExamplesAloneSaysNoHowSure() throws IOException {
    forAll(integers()).example(1).tries(0).check(number -> assertEquals(number, number));
    described(events().get(0));
    assertThat(event(0).has("howSure")).isFalse();
  }

  @Test
  void stepsPassingCountRuns() throws IOException {
    var neverNegative =
        steps(StepsTest.Counter::new)
            .step(
                "add",
                integers().atLeast(0).atMost(10),
                (counter, amount) -> counter.value += amount)
            .invariant("never negative", counter -> counter.value >= 0);
    forAll(neverNegative).seed(1).tries(5).check();
    described(events().get(0));
    assertEquals("runs", event(0).get("howSure").get("unit").asString());
  }

  /**
   * A counterexample's id is the one its file holds, and is decision 52's: {@code c} and the first
   * 8 hex digits of the SHA-256 of the property's id, a newline and the choices as saved.
   */
  @Test
  void aCounterexampleHasTheIdItsFileHas() throws Exception {
    System.setProperty(Settings.REPLAY, "true");
    assertThrows(
        PropertyFailure.class,
        () -> forAll(integers()).seed(0x5eed).check(number -> assertThat(number).isLessThan(10)));
    var saved = new java.util.LinkedHashMap<String, String>();
    try (var files = Files.list(dir.resolve("counterexamples"))) {
      for (var line : Files.readAllLines(files.findFirst().orElseThrow())) {
        saved.put(line.substring(0, line.indexOf('=')), line.substring(line.indexOf('=') + 1));
      }
    }
    var property = "io.proptastic.SchemasTest#aCounterexampleHasTheIdItsFileHas()";
    var hash =
        MessageDigest.getInstance("SHA-256")
            .digest((property + "\n" + saved.get("choices")).getBytes(StandardCharsets.UTF_8));
    var id = "c" + HexFormat.of().formatHex(hash).substring(0, 8);
    assertEquals(List.of("id", "seed", "choices"), List.copyOf(saved.keySet()));
    assertEquals(id, saved.get("id"));
    assertEquals(id, event(0).get("id").asString());
  }

  @Test
  void aFailureFoundIsAnEventTheSchemaDescribes() throws IOException {
    assertThrows(
        PropertyFailure.class,
        () ->
            forAll(integers(), strings())
                .seed(0x5eed)
                .check((number, text) -> assertThat(number).isLessThan(10)));
    var event = events().get(0);
    described(event);
    assertThat(event).contains("\"reason\":\"property-failed\"", "\"pin\":", "\"location\":");
  }

  @Test
  void aPinnedExampleFailingIsAnEventTheSchemaDescribes() throws IOException {
    assertThrows(
        PropertyFailure.class,
        () ->
            forAll(integers()).example(50).via("issue 1").check(number -> assertEquals(0, number)));
    var event = events().get(0);
    described(event);
    assertThat(event).contains("\"example\":1");
  }

  @Test
  void stepsFailingAreAnEventTheSchemaDescribes() throws IOException {
    assertThrows(PropertyFailure.class, () -> forAll(counting()).seed(1).check());
    described(events().get(0));
  }

  /** Failed with no counterexample, a property writes why, whole (decision 218). */
  @Test
  void aFailedHealthCheckIsAnEventTheSchemaDescribes() throws IOException {
    var filtered = integers().atLeast(1).atMost(1_000).filter(number -> number % 10 == 0);
    var thrown =
        assertThrows(
            IllegalStateException.class,
            () -> forAll(filtered).seed(0x5eed).check(number -> assertThat(number).isPositive()));
    var event = inconclusive("healthCheck", thrown);
    assertThat(event.get("names").toString()).isEqualTo("[\"filter\"]");
    assertEquals("0x5eed", event.get("seed").asString());
    assertThat(event.get("tries").asInt() + event.get("discarded").asInt())
        .as("the draws before the one it was judged on")
        .isEqualTo(99);
    assertEquals("SchemasTest#aFailedHealthCheckIsAnEventTheSchemaDescribes", property(event));
  }

  @Test
  void givingUpIsAnEventTheSchemaDescribes() throws IOException {
    var thrown =
        assertThrows(
            IllegalStateException.class,
            () ->
                forAll(integers())
                    .tries(10)
                    .allow("filter", "this is the run that gives up")
                    .check(number -> assume(false)));
    var event = inconclusive("gaveUp", thrown);
    assertThat(event.get("names").toString()).isEqualTo("[\"assume()\"]");
    assertEquals(0, event.get("tries").asInt());
    assertEquals(101, event.get("discarded").asInt());
  }

  @Test
  void givingUpNamesWhatDiscardedTheMostTries() throws IOException {
    // about 9 in 10 tries end in the filter, the rest in the assumption
    var filtered =
        integers()
            .atLeast(1)
            .atMost(1_000)
            .flatMap(of -> of % 10 == 0 ? integers() : integers().filter(number -> false));
    var thrown =
        assertThrows(
            IllegalStateException.class,
            () ->
                forAll(filtered)
                    .seed(0x5eed)
                    .tries(10)
                    .allow("filter", "this is the run that gives up")
                    .check(number -> assume(false)));
    var names = inconclusive("gaveUp", thrown).get("names");
    assertEquals(1, names.size());
    assertThat(names.get(0).asString()).contains("filter");
  }

  @Test
  void aLabelTooRareIsAnEventTheSchemaDescribes() throws IOException {
    var thrown =
        assertThrows(
            AssertionError.class,
            () ->
                forAll(integers().atLeast(1).atMost(1_000))
                    .seed(0x5eed)
                    .check(number -> {
                      classify(true, "any");
                      require(10, number == 500, "five hundred");
                    }));
    var event = inconclusive("coverage", thrown);
    assertThat(thrown).hasMessageContaining(" 100.0%");
    // milliseconds, not the clock's own nanoseconds
    assertThat(event.get("durationMs").asLong()).isBetween(0L, 60_000L);
    assertThat(event.get("names").toString()).isEqualTo("[\"five hundred\"]");
    assertThat(thrown).hasMessageContaining(" in " + event.get("tries").asInt() + " tries");
  }

  @Test
  void aLabelUntoldIsAnEventWhenItFailsTheProperty() throws IOException {
    var tries = new java.util.concurrent.atomic.AtomicInteger();
    System.setProperty(Setting.INCOMPLETE.property(), "fail");
    try {
      var thrown =
          assertThrows(
              AssertionError.class,
              () ->
                  forAll(booleans())
                      .seed(0x5eed)
                      .check(flag -> require(10, tries.incrementAndGet() % 11 == 0, "eleventh")));
      var event = inconclusive("coverage", thrown);
      assertThat(event.get("names").toString()).isEqualTo("[\"eleventh\"]");
      assertEquals(6_400, event.get("tries").asInt());
    } finally {
      System.clearProperty(Setting.INCOMPLETE.property());
    }
  }

  @Test
  void anOutcomeUnmetIsAnEventInPlaceOfThePasss() throws IOException {
    Property1.Check<Integer> check = number -> {};
    var pass = forAll(integers()).seed(0x5eed).tries(7).passing(check, values -> {});
    var event = inconclusive("outcomes", pass.unmet("century", "century never came up"));
    assertThat(event.get("names").toString()).isEqualTo("[\"century\"]");
    assertEquals(7, event.get("tries").asInt());
  }

  /** A check made once the tries ran failed, and none of them fails run again. */
  @Test
  void aFailureNoTryRepeatsIsAnEventTheSchemaDescribes() throws IOException {
    Property1.Check<Integer> check = number -> {};
    var thrown =
        assertThrows(
            AssertionError.class,
            () ->
                forAll(integers()).seed(0x5eed).tries(7).passing(check, values -> {}, () -> true));
    assertThat(thrown).hasMessageContaining("no run fails when run again");
    var event = inconclusive("flaky", thrown);
    assertThat(event.get("names").isEmpty()).isTrue();
    assertEquals(7, event.get("tries").asInt());
  }

  /** A stateful test that can't say it visited every state, so nothing was the counterexample. */
  @Test
  void aStateThatLeavesSomethingOutIsAnEventTheSchemaDescribes() throws IOException {
    var lamps =
        steps(() -> new boolean[2])
            .step("one", lamp -> lamp[0] = !lamp[0])
            .step("both", lamp -> lamp[1] = lamp[0]);
    var thrown =
        assertThrows(
            IllegalStateException.class, () -> forAll(lamps).inEveryState(lamp -> lamp[1]).check());
    assertThat(thrown).hasMessageContaining("two runs reach one state, then go on differently");
    var event = inconclusive("states", thrown);
    assertThat(event.get("names").isEmpty()).isTrue();
  }

  /** A fuzz search claims no pass, so a check made after it has no property's failure to write. */
  @Test
  void anOutcomeUnmetAfterASearchWritesNoEvent() throws IOException {
    Fuzzing.arm(new Fuzzing.Plan(null, 5, Duration.ZERO, 5, progress -> {}, List.of()));
    Property1.Check<Integer> check = number -> {};
    var pass = forAll(integers()).passing(check, values -> {}, () -> false);
    assertThat(pass.unmet("century", "century never came up")).hasMessage("century never came up");
    assertThat(dir.resolve("events")).doesNotExist();
  }

  /** The one event written: of a property that failed with no counterexample, as `thrown` says. */
  private JsonNode inconclusive(String why, Throwable thrown) throws IOException {
    assertThat(events()).singleElement().satisfies(SchemasTest::described);
    var event = event(0);
    assertEquals("property-inconclusive", event.get("reason").asString());
    assertEquals(why, event.get("why").asString());
    assertEquals(thrown.getMessage(), event.get("rendered").asString());
    assertThat(event.has("rerun")).isTrue();
    return event;
  }

  private static String property(JsonNode event) {
    return event.get("property").asString();
  }

  /** Steps adding up to 10 at a time, which must stay below 15: a few steps break it. */
  private static Steps<StepsTest.Counter> counting() {
    return steps(StepsTest.Counter::new)
        .step("add", integers().atLeast(0).atMost(10), (counter, amount) -> counter.value += amount)
        .invariant("stays below 15", counter -> counter.value < 15);
  }

  @Test
  void theManifestIsWhatItsSchemaDescribes() throws IOException {
    forAll(integers()).seed(0x1).tries(3).check(number -> assertEquals(number, number));
    forAll(lists(integers()), strings()).tries(3).check((xs, text) -> assertEquals(xs, xs));
    var manifest = Files.readString(dir.resolve(Manifest.FILE), StandardCharsets.UTF_8);
    assertThat(problems(STRICT_MANIFEST, manifest)).as("the manifest: %s", manifest).isEmpty();
  }

  @Test
  void aStrictReadingRefusesAFieldNoSchemaNames() {
    var event =
        "{\"schema\":\"proptastic.events/v1\",\"edition\":\"java\",\"reason\":\"property-passed\","
            + "\"property\":\"A#b\",\"run\":\"0123456789abcdef\","
            + "\"started\":\"2026-12-02T21:24:13.120Z\",\"tries\":1,\"discarded\":0,\"seed\":\"0x1\",\"corpus\":0,"
            + "\"profile\":\"local\",\"statistics\":{},\"durationMs\":1}";
    assertThat(problems(STRICT_EVENTS, event)).isEmpty();
    assertThat(problems(STRICT_EVENTS, event.replace("\"corpus\"", "\"corpsu\""))).isNotEmpty();
    assertThat(problems(STRICT_EVENTS, event.replace("property-passed", "property-paused")))
        .isNotEmpty();
  }

  /** The event files the run wrote, one line each. */
  private List<String> events() throws IOException {
    try (var files = Files.list(dir.resolve("events"))) {
      var paths = files.sorted().toList();
      var events = new java.util.ArrayList<String>();
      for (var path : paths) {
        events.add(Files.readString(path, StandardCharsets.UTF_8).strip());
      }
      return events;
    }
  }

  /**
   * A {@code run-failed} the CLI writes before it has chosen an edition has none, and is an event
   * the schema describes; a property's event without one isn't (decision 68).
   */
  @Test
  void aRunFailedNeedsAnEditionOnlyOnceOneIsChosen() throws IOException {
    var early =
        "{\"schema\":\"proptastic.events/v1\",\"reason\":\"run-failed\",\"code\":\"unknown-option\","
            + "\"message\":\"no option --tires\",\"help\":[],\"exitCode\":2,"
            + "\"rendered\":\"proptastic: no option --tires\"}";
    described(early);
    described(early.replace("\"reason\"", "\"edition\":\"java\",\"reason\""));
    forAll(integers()).tries(3).check(number -> assertEquals(number, number));
    var passed = (ObjectNode) event(0);
    passed.remove("edition");
    assertThat(problems(STRICT_EVENTS, passed.toString())).isNotEmpty();
  }

  /**
   * {@code run --format=jsonl} begins with {@code run-started} and ends with {@code run-finished},
   * as the CLI writes them (decision 73), and a field neither names is refused.
   */
  @Test
  void theClisRunStartedAndFinishedAreEventsTheSchemaDescribes() {
    var started =
        "{\"schema\":\"proptastic.events/v1\",\"reason\":\"run-started\",\"edition\":\"java\","
            + "\"project\":\"/work/shop\",\"host\":\"maven\",\"command\":\"./mvnw test\","
            + "\"chosen\":null}";
    described(started);
    described(started.replace("null", "[\"com.example.SortTest#sortKeepsSize()\"]"));
    var finished =
        "{\"schema\":\"proptastic.events/v1\",\"reason\":\"run-finished\",\"edition\":\"java\","
            + "\"passed\":2,\"failed\":0,\"missing\":[],\"registered\":null,"
            + "\"overridden\":[{\"setting\":\"tries\",\"option\":\"--tries=50\",\"asked\":\"50\","
            + "\"ran\":\"1000\",\"by\":\"build\",\"properties\":[\"A#b()\"]}],"
            + "\"warnings\":[],\"durationMs\":3861,\"exitCode\":0}";
    described(finished);
    assertThat(problems(STRICT_EVENTS, finished.replace("\"by\"", "\"who\""))).isNotEmpty();
    assertThat(problems(STRICT_EVENTS, started.replace("maven", "ant"))).isNotEmpty();
  }

  /** {@code doctor --format=jsonl}'s lines, as the CLI writes them (decision 228). */
  @Test
  void theClisDoctorFindingAndFinishedAreEventsTheSchemaDescribes() {
    var found =
        "{\"schema\":\"proptastic.events/v1\",\"reason\":\"doctor-finding\",\"edition\":\"java\","
            + "\"check\":\"slow-properties\",\"level\":\"improve\","
            + "\"message\":\"1 of 3 properties takes 99% of the time, 1m02s of 1m02s\","
            + "\"location\":{\"file\":\".proptastic/proposals.yaml\",\"line\":3},"
            + "\"detail\":[\"the proposal has no id\"],\"files\":[\"SortTest.java\"],"
            + "\"properties\":[{\"property\":\"SortTest#holds\",\"tries\":100,\"discarded\":100,"
            + "\"durationMs\":62000}],\"command\":\"proptastic run\"}";
    described(found);
    assertThat(problems(STRICT_EVENTS, found.replace("\"level\"", "\"grade\""))).isNotEmpty();
    assertThat(problems(STRICT_EVENTS, found.replace("\"tries\"", "\"tried\""))).isNotEmpty();
    var finished =
        "{\"schema\":\"proptastic.events/v1\",\"reason\":\"doctor-finished\",\"edition\":\"java\","
            + "\"passed\":true,\"broken\":0,\"improve\":1,\"fine\":9,"
            + "\"waiting\":[\"corpus-unused\"],\"ranAt\":\"2026-12-30T16:04:11.120Z\"}";
    described(finished);
    assertThat(problems(STRICT_EVENTS, finished.replace("\"fine\"", "\"good\""))).isNotEmpty();
  }

  /**
   * A report as the CLI writes it (decision 76): the run, then each property with its event as the
   * library wrote it; and a field the schema doesn't name is refused.
   */
  @Test
  void aReportIsWhatItsSchemaDescribes() throws IOException {
    forAll(integers()).tries(3).check(number -> assertEquals(number, number));
    var event = events().get(0);
    var report =
        "{\"schema\":\"proptastic.report/v1\",\"edition\":\"java\","
            + "\"tool\":{\"name\":\"proptastic\",\"version\":\"0.1.0\"},\"command\":\"run\","
            + "\"project\":\"/work/shop\",\"host\":\"maven\",\"ran\":\"./mvnw test\","
            + "\"started\":\"2026-12-03T06:00:00.000Z\",\"durationMs\":3861,\"exitCode\":0,"
            + "\"asked\":{\"tries\":\"50\",\"replay\":false},"
            + "\"totals\":{\"passed\":1,\"failed\":0,\"didntRun\":0,\"added\":0,\"registered\":1},"
            + "\"overridden\":[],\"warnings\":[],\"changes\":null,"
            + "\"properties\":[{\"id\":\"A#b()\",\"name\":\"A#b\",\"module\":\".\",\"task\":\"test\","
            + "\"at\":{\"path\":\"A.java\",\"line\":3},\"verdict\":\"passed\",\"event\":"
            + event
            + ",\"counterexample\":null,\"corpus\":0}]}";
    assertThat(problems(STRICT_REPORT, report)).as("a report: %s", report).isEmpty();
    assertThat(problems(STRICT_REPORT, report.replace("\"corpus\"", "\"coverage\""))).isNotEmpty();
    var changed =
        report.replace(
            "\"changes\":null", "\"changes\":{\"newlyFailing\":[],\"fixed\":[\"A#b()\"]}");
    assertThat(problems(STRICT_REPORT, changed)).isEmpty();
    assertThat(problems(STRICT_REPORT, report.replace("didntRun\":0", "skipped\":0"))).isNotEmpty();
  }

  /** The proposals file as the CLI writes it is what its schema describes, and no other. */
  @Test
  void aProposalsFileIsWhatItsSchemaDescribes() {
    assertThat(problems(STRICT_PROPOSALS, proposals(PROPOSALS_FILE))).isEmpty();
    assertThat(proposals(PROPOSALS_FILE)).contains("\"reason\":\"it's the cart with no items\"");
    // a value that spans lines is double-quoted, its line breaks \n
    assertThat(proposals(PROPOSALS_FILE))
        .contains("\"counterexample\":\"xs = [\\n    0,\\n    0]\"");
    var wrong =
        List.of(
            PROPOSALS_FILE.replace("id: c4f1a2b9e", "id: c4f1a2b9"),
            PROPOSALS_FILE.replace("found: run", "found: hand"),
            PROPOSALS_FILE.replace("    code: 'forAll(lists(integers()))'\n", ""),
            PROPOSALS_FILE.replace("at: 'com/example/SortTest.java:14'", "at: 'SortTest.java'"),
            PROPOSALS_FILE.replace("    reason: 'the empty list after a remove'\n", ""),
            PROPOSALS_FILE.replace("seed: '0x5eed'", "seed: '5eed'"),
            PROPOSALS_FILE.replace("when: '2026-12-03T01:02:03.004Z'", "when: 'yesterday'"),
            PROPOSALS_FILE.replace("found: fuzz", "found: fuzz\n    fixed: 'later'"));
    for (var proposal : wrong) {
      assertThat(proposal).isNotEqualTo(PROPOSALS_FILE);
      assertThat(problems(STRICT_PROPOSALS, proposals(proposal))).as(proposal).isNotEmpty();
    }
  }

  /**
   * The run's files the docs show, docs/src/data/run, which RunFilesTest holds to a run, are what
   * their schemas describe, and no other: the event and the manifest a page lays out.
   */
  @Test
  void theFilesTheDocsShowAreWhatTheirSchemasDescribe() throws IOException {
    var run = Path.of("docs/src/data/run");
    assertThat(problems(STRICT_EVENTS, Files.readString(run.resolve("event.json")))).isEmpty();
    assertThat(problems(STRICT_MANIFEST, Files.readString(run.resolve("properties.json"))))
        .isEmpty();
  }

  /** The library neither writes nor reads the proposals: a failure saved leaves none. */
  @Test
  void theLibraryLeavesTheProposalsAlone() throws IOException {
    System.setProperty(Settings.REPLAY, "true");
    var proposals = Path.of(".proptastic", "proposals.yaml");
    var before = Files.exists(proposals);
    assertThrows(
        PropertyFailure.class,
        () -> forAll(integers()).seed(0x5eed).check(number -> assertThat(number).isLessThan(10)));
    assertThat(Files.exists(proposals)).isEqualTo(before);
    try (var written = Files.walk(dir)) {
      assertThat(written.map(Path::getFileName).map(Path::toString))
          .doesNotContain("proposals.yaml");
    }
  }

  /**
   * A proposals file read as mutastic reads its own, into the JSON its schema describes: each
   * {@code - id:} line starts a proposal, then a {@code key: value} a line, a value in single
   * quotes with a quote inside doubled.
   */
  private static String proposals(String yaml) {
    var mapper = JsonMapper.shared();
    var document = mapper.createObjectNode();
    var list = document.putArray("proposals");
    @Nullable ObjectNode proposal = null;
    for (var raw : yaml.lines().toList()) {
      var line = raw.strip();
      if (line.isEmpty() || line.startsWith("#") || line.equals("proposals:")) {
        continue;
      }
      if (line.startsWith("- ")) {
        proposal = list.addObject();
        line = line.substring(2);
      }
      int colon = line.indexOf(':');
      var value = line.substring(colon + 1).strip();
      if (value.length() >= 2 && value.startsWith("'") && value.endsWith("'")) {
        value = value.substring(1, value.length() - 1).replace("''", "'");
      } else if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
        value = doubleQuoted(value.substring(1, value.length() - 1));
      }
      Objects.requireNonNull(proposal).put(line.substring(0, colon), value);
    }
    return document.toString();
  }

  /** A double-quoted YAML value's escapes read: a line break, a double quote and a backslash. */
  private static String doubleQuoted(String quoted) {
    var out = new StringBuilder();
    for (int at = 0; at < quoted.length(); at++) {
      char each = quoted.charAt(at);
      if (each == '\\' && at + 1 < quoted.length()) {
        char next = quoted.charAt(++at);
        out.append(next == 'n' ? '\n' : next);
      } else {
        out.append(each);
      }
    }
    return out.toString();
  }

  /** The {@code index}th event the run wrote, read. */
  private JsonNode event(int index) throws IOException {
    return JsonMapper.shared().readTree(events().get(index));
  }

  private static void described(String event) {
    assertThat(problems(STRICT_EVENTS, event)).as("an event: %s", event).isEmpty();
  }

  static JsonNode read(Path file) {
    return JsonMapper.shared().readTree(file.toFile());
  }

  /** A schema of its own registry, so two readings of one {@code $id} don't meet. */
  private static Schema schema(JsonNode schema) {
    return SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12).getSchema(schema);
  }

  private static List<String> problems(Schema schema, String json) {
    return schema.validate(json, InputFormat.JSON).stream().map(Error::toString).toList();
  }

  /**
   * The schema with every object it describes closed, and only the reasons it describes allowed.
   */
  private static JsonNode strict(JsonNode published) {
    var strict = (ObjectNode) closed(published);
    var reasons = strict.arrayNode();
    strict
        .get("allOf")
        .forEach(
            branch -> reasons.add(branch.get("if").get("properties").get("reason").get("const")));
    ((ObjectNode) strict.get("properties").get("reason")).set("enum", reasons);
    return strict;
  }

  /** The schema with every object schema in it closed: no properties but those it names. */
  private static JsonNode closed(JsonNode published) {
    var closed = (ObjectNode) published.deepCopy();
    close(closed);
    if (closed.has("$defs")) {
      closed.get("$defs").values().forEach(SchemasTest::close);
    }
    return closed;
  }

  /**
   * Closes {@code schema} if it names properties, then each schema inside it: its properties', its
   * items' and its branches'. A condition ({@code if}) is left as it is, or it would stop matching.
   * An object whose fields its {@code allOf} branches name too, as an event's envelope is, stays
   * open: its branches are closed instead.
   */
  private static void close(JsonNode schema) {
    if (!(schema instanceof ObjectNode object)) {
      return;
    }
    if (object.has("properties") && !object.has("additionalProperties") && !object.has("allOf")) {
      object.put("additionalProperties", false);
    }
    if (object.has("properties")) {
      object.get("properties").values().forEach(SchemasTest::close);
    }
    for (var keyword : SCHEMAS) {
      var inside = object.get(keyword);
      if (inside != null && inside.isArray()) {
        inside.values().forEach(SchemasTest::close);
      } else if (inside != null) {
        close(inside);
      }
    }
  }
}
