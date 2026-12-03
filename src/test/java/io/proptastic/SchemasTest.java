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
import io.proptastic.core.Manifest;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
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

  /** The schema keywords whose values are schemas, or arrays or maps of them, closed in turn. */
  private static final Set<String> SCHEMAS = Set.of("items", "oneOf", "anyOf", "allOf", "then");

  private static final Schema STRICT_EVENTS = schema(strict(read(EVENTS)));
  private static final Schema STRICT_MANIFEST = schema(closed(read(MANIFEST)));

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
    var counting =
        steps(StepsTest.Counter::new)
            .step(
                "add",
                integers().atLeast(0).atMost(10),
                (counter, amount) -> counter.value += amount)
            .invariant("stays below 15", counter -> counter.value < 15);
    assertThrows(PropertyFailure.class, () -> forAll(counting).seed(1).check());
    described(events().get(0));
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
            + "\"property\":\"A#b\",\"tries\":1,\"discarded\":0,\"seed\":\"0x1\",\"corpus\":0,"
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
