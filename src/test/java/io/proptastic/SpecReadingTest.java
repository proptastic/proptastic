package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.Settings;
import io.proptastic.core.TlaValue;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A stateful test that follows a TLA+ spec's state graph.
 *
 * <p>Reading a spec, with no TLC run; SpecTest, in the integration tier, follows one.
 */
class SpecReadingTest {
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

  /** A count the steps raise. */
  static final class Counter {
    int value;
  }

  /** TLC's dump of a counter from 0 to 2: Inc, and Reset, which no step here takes. */
  private Path graph(boolean last) throws IOException {
    var history = last ? "\\n/\\\\ last = <<\\\"%s\\\">>" : "";
    var lines =
        List.of(
            "strict digraph DiskGraph {",
            "1 [label=\"/\\\\ x = 0" + history.formatted("Init") + "\",style = filled]",
            "1 -> 2 [label=\"Inc\",color=\"black\",fontcolor=\"black\"];",
            "2 [label=\"/\\\\ x = 1" + history.formatted("Inc") + "\"];",
            "2 -> 3 [label=\"Inc\",color=\"black\",fontcolor=\"black\"];",
            "3 [label=\"/\\\\ x = 2" + history.formatted("Inc") + "\"];",
            "3 -> 4 [label=\"Reset\",color=\"black\",fontcolor=\"black\"];",
            "4 [label=\"/\\\\ x = 0" + history.formatted("Reset") + "\"];",
            "}");
    var file = dir.resolve(last ? "counter.dot" : "no-last.dot");
    Files.write(file, lines);
    return file;
  }

  @Test
  void aSpecWithoutAHistoryVariableIsRefused() throws IOException {
    var graph = graph(false);
    var refused =
        assertThrows(
            IllegalArgumentException.class,
            () ->
                spec(
                    "Counter",
                    graph,
                    (Counter counter) -> Map.of("x", counter.value),
                    counter -> true));
    assertTrue(
        refused.getMessage().startsWith("spec Counter's graph has no `last` history variable"),
        refused.getMessage());
  }

  @Test
  void byDefaultSpecsAreInModelsTla() {
    var missing =
        assertThrows(
            java.io.UncheckedIOException.class,
            () ->
                spec("Nowhere", (Counter counter) -> Map.of("x", counter.value), counter -> true));
    assertTrue(
        missing.getMessage().contains(Path.of("models", "tla", "Nowhere.dot").toString()),
        missing.getMessage());
  }

  /**
   * A spec and its config with no graph are followed by TLC traces, but an empty config names
   * nothing to check: the spec is read by its graph, so the missing graph is what's said.
   */
  @Test
  void aSpecBesideAnEmptyConfigIsReadByItsGraph() throws IOException {
    Files.writeString(
        dir.resolve("Counter.tla"),
        """
        ---- MODULE Counter ----
        EXTENDS Naturals
        VARIABLE x
        Init == x = 0
        Next == x' = x + 1
        ====
        """);
    Files.writeString(dir.resolve("Counter.cfg"), "");
    var graph = dir.resolve("Counter.dot");
    var missing =
        assertThrows(
            java.io.UncheckedIOException.class,
            () ->
                spec(
                    "Counter",
                    graph,
                    (Counter counter) -> Map.of("x", counter.value),
                    counter -> true));
    assertTrue(missing.getMessage().contains(graph.toString()), missing.getMessage());
  }

  /** TLC prints a function with nothing in it as it does an empty sequence. */
  @Test
  void anEmptyMapIsWhatTlcPrintsForAnEmptyFunction() {
    assertEquals(Spec.plain(TlaValue.read("<<>>")), Spec.plain(Map.of()));
    assertEquals(
        Spec.plain(TlaValue.read("(A :> <<>> @@ B :> <<1>>)")),
        Spec.plain(Map.of("A", Map.of(), "B", List.of(1))));
    assertEquals(Map.of("1", 1L), Spec.plain(Map.of(1, 1)));
  }

  /** A state's record of maps. */
  record Shelves(Map<String, Integer> books) {}

  /** What a record or an array holds is read as a map's or a list's is. */
  @Test
  void anEmptyMapInARecordOrAnArrayIsAnEmptyFunctionToo() {
    assertEquals(Map.of("books", List.of()), Spec.plain(new Shelves(Map.of())));
    assertEquals(List.of(List.of(), 1L), Spec.plain(new Object[] {Map.of(), 1}));
  }

  @Test
  void tlcsValuesAreReadAsJavasOwn() {
    assertEquals(Map.of("A", "new", "B", 15L), TlaValue.read("(A :> \"new\" @@ B :> 15)"));
    assertEquals(List.of("Reserve", "B"), TlaValue.read("<<\"Reserve\", B>>"));
    assertEquals(Set.of(1L, 2L), TlaValue.read("{1, 2}"));
    assertEquals(Map.of("held", -1L, "open", true), TlaValue.read("[held |-> -1, open |-> TRUE]"));
    assertThrows(IllegalArgumentException.class, () -> TlaValue.read("<<1"));
  }
}
