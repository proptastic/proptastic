package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.Events;
import io.proptastic.core.GradleWorker;
import io.proptastic.core.Manifest;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The run's manifest: every property that started, one line each, for a tool to read. */
class ManifestTest {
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
    System.clearProperty(Events.SETTING);
  }

  private JsonNode manifest() throws Exception {
    return JsonMapper.builder().build().readTree(dir.resolve(Manifest.FILE).toFile());
  }

  private void sortsKeepSize() {
    forAll(lists(integers())).seed(0x5eed).tries(7).check(xs -> assertEquals(xs.size(), xs.size()));
  }

  @Test
  void eachPropertyIsALineWithTheContractsFields() throws Exception {
    sortsKeepSize();
    var said = manifest();
    assertEquals(Manifest.SCHEMA, said.get("schema").asString());
    assertEquals("java", said.get("edition").asString());
    var properties = said.get("properties");
    // one line a test: two checks in one test share its id
    assertEquals(1, properties.size());
    var first = properties.get(0);
    var fields = new ArrayList<String>();
    first.propertyNames().forEach(fields::add);
    assertEquals(Manifest.FIELDS, fields);
    assertEquals(
        "io.proptastic.ManifestTest#eachPropertyIsALineWithTheContractsFields()",
        first.get("id").asString());
    assertEquals("eachPropertyIsALineWithTheContractsFields", first.get("method").asString());
    assertEquals("lists(integers[-2147483648,2147483647])[0,100]", first.get("domains").asString());
    assertEquals("0x5eed", first.get("seed").asString());
    assertEquals("chain", first.get("seeded").asString());
    assertEquals(7, first.get("tries").asInt());
    // one line a property, so a reader can take the file apart by lines too
    var lines = Files.readAllLines(dir.resolve(Manifest.FILE));
    assertEquals(3, lines.size());
  }

  @Test
  void atIsWhereForAllWasCalled() throws Exception {
    int line = new Throwable().getStackTrace()[0].getLineNumber() + 1;
    forAll(integers()).seed(0x1).tries(1).check(number -> assertEquals(number, number));
    var at = manifest().get("properties").get(0).get("at");
    assertEquals("io/proptastic/ManifestTest.java", at.get("path").asString());
    // the forAll's line, not the line .check is on
    assertEquals(line, at.get("line").asInt());
  }

  /** A worker of the {@code test} task runs this test, which the manifest says. */
  @Test
  void taskIsTheHostsTaskThatRanIt() throws Exception {
    GradleWorker.run(
        "test",
        () -> forAll(integers()).seed(0x1).tries(1).check(number -> assertEquals(number, number)));
    assertEquals("test", manifest().get("properties").get(0).get("task").asString());
  }

  /** The name the test's framework shows, beside its method's, for a tool to show and select by. */
  @Test
  @DisplayName("the manifest keeps a test's display name")
  void displayNameIsTheNameItsFrameworkShows() throws Exception {
    sortsKeepSize();
    var first = manifest().get("properties").get(0);
    assertEquals("displayNameIsTheNameItsFrameworkShows", first.get("method").asString());
    assertEquals("the manifest keeps a test's display name", first.get("displayName").asString());
  }

  @Test
  void aTestItsFrameworkNamesNoOtherWayHasNoDisplayName() throws Exception {
    sortsKeepSize();
    assertTrue(manifest().get("properties").get(0).get("displayName").isNull());
  }

  /** A nested class's property keeps the id it had: its class's binary name and its signature. */
  @Nested
  class WhenNested {
    @Test
    void itsIdIsItsClasssBinaryNameAndSignature() throws Exception {
      sortsKeepSize();
      var first = manifest().get("properties").get(0);
      assertEquals(
          "io.proptastic.ManifestTest$WhenNested#itsIdIsItsClasssBinaryNameAndSignature()",
          first.get("id").asString());
      assertEquals("io.proptastic.ManifestTest$WhenNested", first.get("class").asString());
      assertEquals("itsIdIsItsClasssBinaryNameAndSignature()", first.get("signature").asString());
    }
  }

  @Test
  void runningAgainReplacesThePropertysLine() throws Exception {
    sortsKeepSize();
    forAll(integers()).seed(0x2).check(number -> assertEquals(number, number));
    forAll(integers()).seed(0x3).check(number -> assertEquals(number, number));
    var properties = manifest().get("properties");
    assertEquals(1, properties.size());
    assertEquals("0x3", properties.get(0).get("seed").asString());
    forAll(integers()).check(number -> assertEquals(number, number));
    assertEquals("random", manifest().get("properties").get(0).get("seeded").asString());
  }

  /** A property no chain seeds draws a fresh seed each run. */
  @Test
  void anUnseededRunDrawsAFreshSeed() throws Exception {
    var seeds = new java.util.HashSet<String>();
    for (int run = 0; run < 2; run++) {
      forAll(integers()).tries(1).check(number -> assertEquals(number, number));
      seeds.add(manifest().get("properties").get(0).get("seed").asString());
    }
    assertEquals(2, seeds.size(), seeds.toString());
  }

  /** A saved counterexample that fails again still has its line, written before it's tried. */
  @Test
  void aSavedFailureFailingAgainHasItsLine() throws Exception {
    System.setProperty(Settings.REPLAY, "true");
    Runnable small = () -> forAll(integers()).seed(0x5eed).check(number -> assertTrue(number < 9));
    assertThrows(PropertyFailure.class, small::run);
    Files.delete(dir.resolve(Manifest.FILE));
    assertThrows(PropertyFailure.class, small::run);
    assertEquals(1, manifest().get("properties").size());
  }

  @Test
  void aMutantsRunWritesNone() {
    System.setProperty(Events.SETTING, "false");
    sortsKeepSize();
    assertFalse(Files.exists(dir.resolve(Manifest.FILE)));
  }

  @Test
  void writersAtOnceLoseNoLine() throws Exception {
    var pool = Executors.newFixedThreadPool(8);
    var writes = new ArrayList<java.util.concurrent.Future<?>>();
    for (int i = 0; i < 64; i++) {
      var line = new LinkedHashMap<String, Object>();
      line.put("id", "p" + i + "()");
      line.put("class", "with \"quotes\", and {braces}");
      writes.add(pool.submit(() -> Manifest.record(dir, line)));
    }
    pool.shutdown();
    assertThat(pool.awaitTermination(30, TimeUnit.SECONDS)).isTrue();
    for (var write : writes) {
      write.get();
    }
    var ids = new ArrayList<String>();
    manifest()
        .get("properties")
        .values()
        .forEach(property -> ids.add(property.get("id").asString()));
    assertEquals(64, ids.size());
    assertThat(ids).isSorted().doesNotHaveDuplicates();
    assertThat(ids).containsAll(List.of("p0()", "p63()"));
  }
}
