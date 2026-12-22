package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The Java edition's side of the contract's conformance scenarios (decision 113): each scenario,
 * written in words in the contract, is a property here, and what its failure reports, masked as the
 * contract's masks say, is the scenario's report line for line. Every edition runs the same
 * scenarios against the same reports, so what's left after the masks reads the same in all of them.
 * And the Java edition, the reference, says each difference and scenario is implemented.
 */
class ConformanceTest {
  private static final JsonNode CONTRACT = read();
  private static final JsonNode CONFORMANCE = CONTRACT.get("conformance");

  /** The masks this edition applies, in the contract's order: a new one fails until it's here. */
  private static final List<String> MASKS =
      List.of("test", "tries", "seed", "names", "pin", "facts");

  private static final Pattern TEST = Pattern.compile("^(?<test>\\S+) failed ");
  private static final Pattern TRIES =
      Pattern.compile(" failed after (?<tries>1 try|[\\d,]+ tries) ");
  private static final Pattern SEED = Pattern.compile("\\(seed (?<seed>0x[0-9a-f]+)\\)");
  private static final Pattern NAME =
      Pattern.compile("(?<before>counterexample: |, )(?<name>[a-z][A-Za-z0-9]*) = ");
  private static final Pattern PIN = Pattern.compile("^(?<key> *pin it: ).*$");
  private static final Pattern DROPPED = Pattern.compile("^ *(?<key>rerun|failed at|saved): .*$");

  /** Each scenario as a Java property, by its id. */
  private static final Map<String, Executable> SCENARIOS =
      Map.of(
          "C1",
          () ->
              forAll(lists(integers()))
                  .seed(1)
                  .check(xs -> assertEquals(xs.size(), new HashSet<>(xs).size())),
          "C2",
          () -> forAll(integers()).seed(1).check(number -> assertTrue(number < 100)),
          "C3",
          () -> forAll(strings()).seed(1).check(text -> assertTrue(text.length() < 3)),
          "C4",
          () -> forAll(booleans()).seed(1).check(flag -> assertFalse(flag)),
          "C5",
          () -> forAll(integers()).example(5).seed(1).check(number -> assertNotEquals(5, number)),
          "C7",
          () -> forAll(doubles()).seed(1).check(number -> assertFalse(Double.isInfinite(number))),
          "C8",
          () ->
              forAll(lists(doubles()))
                  .example(List.of(1.0E-5, 1.0E-4, 0.001, 9999999.0, 1.0E7, 0.30000000000000004))
                  .seed(1)
                  .check(numbers -> assertTrue(numbers.isEmpty())),
          "C9",
          () ->
              forAll(lists(floats()))
                  .example(List.of(2.4414062E-4f, 1.0E-5f, 1.4E-45f, 1.6777216E7f))
                  .seed(1)
                  .check(numbers -> assertTrue(numbers.isEmpty())),
          "C6",
          () ->
              forAll(lists(integers()))
                  .seed(1)
                  .check(xs -> assertTrue(xs.stream().mapToInt(Integer::intValue).sum() < 100)),
          "C10",
          () ->
              forAll(lists(integers().atLeast(0).atMost(100)).ofSize(5))
                  .seed(1)
                  .check(
                      waits -> assertTrue(waits.stream().mapToInt(Integer::intValue).sum() < 9)));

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
  void theMasksAreTheContracts() {
    assertThat(fields(CONFORMANCE.get("masks"), "mask")).isEqualTo(MASKS);
  }

  @Test
  void eachScenarioIsAJavaProperty() {
    assertThat(SCENARIOS.keySet())
        .containsExactlyInAnyOrderElementsOf(fields(CONFORMANCE.get("scenarios"), "id"));
  }

  @Test
  void eachScenarioReportsWhatTheContractSays() {
    for (var scenario : CONFORMANCE.get("scenarios").values()) {
      var id = scenario.get("id").asString();
      var failed = assertThrows(PropertyFailure.class, SCENARIOS.get(id), id);
      assertThat(masked(failed.report())).as(id).isEqualTo(lines(scenario.get("report")));
    }
  }

  @Test
  void theMasksLeaveWhatEveryEditionShares() {
    var report =
        """
        sortKeepsSize failed after 1,024 tries (seed 0x5eed)
          shrunk counterexample: xs = [0, 0], limit = 3
                         pin it: .example(List.of(0, 0), 3)
                      failed at: src/lib.rs:4
                          rerun: PROPTASTIC_SEED=0x5eed ./gradlew test
                          saved: target/proptastic/counterexamples/c1.txt
        """;
    assertThat(masked(report))
        .containsExactly(
            "<test> failed after <tries> (seed <seed>)",
            "  shrunk counterexample: [0, 0], 3",
            "                 pin it: <pin>");
  }

  /**
   * The reference edition does everything the contract says, every difference and scenario. Its
   * docs may lag, as any edition's may, pending with a card and a target (decision 184).
   */
  @Test
  void javaHasImplementedEverything() {
    var adoption = CONTRACT.get("editions").get("java").get("adoption");
    var docs = new HashSet<String>();
    for (var requirement : CONTRACT.get("docs").get("requirements").values()) {
      docs.add(requirement.get("id").asString());
    }
    var pending = new ArrayList<String>();
    for (var id : adoption.propertyNames()) {
      if (!docs.contains(id) && !adoption.get(id).get("state").asString().equals("implemented")) {
        pending.add(id);
      }
    }
    assertThat(pending).as("the reference edition's entries not implemented").isEmpty();
  }

  /** The report with each mask applied, as lines. */
  private static List<String> masked(String report) {
    var lines = new ArrayList<String>();
    for (var line : report.lines().toList()) {
      if (DROPPED.matcher(line).matches()) {
        continue;
      }
      var header = TEST.matcher(line).replaceFirst("<test> failed ");
      header = TRIES.matcher(header).replaceFirst(" failed after <tries> ");
      header = SEED.matcher(header).replaceFirst("(seed <seed>)");
      var named = NAME.matcher(header).replaceAll("${before}");
      lines.add(PIN.matcher(named).replaceFirst("${key}<pin>"));
    }
    return lines;
  }

  private static List<String> fields(JsonNode array, String field) {
    return StreamSupport.stream(array.values().spliterator(), false)
        .map(entry -> entry.get(field).asString())
        .toList();
  }

  private static List<String> lines(JsonNode array) {
    return StreamSupport.stream(array.values().spliterator(), false)
        .map(JsonNode::asString)
        .toList();
  }

  private static JsonNode read() {
    try {
      var text = Files.readString(Path.of("contract/v1.json"), StandardCharsets.UTF_8);
      return JsonMapper.shared().readTree(text);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
