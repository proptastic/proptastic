package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Setting;
import io.proptastic.core.Settings;
import io.proptastic.core.TlaValue;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A stateful test that follows a TLA+ spec's state graph. */
class SpecTest {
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

  private Spec<Counter> counter() throws IOException {
    return spec(
        "Counter",
        graph(true),
        counter -> Map.of("x", counter.value),
        counter -> counter.value <= 2);
  }

  private static Steps<Counter> raising(Steps.Step0<Counter> inc) {
    return steps(Counter::new).step("inc", inc);
  }

  private static String printed(Runnable property) {
    var was = System.out;
    var bytes = new ByteArrayOutputStream();
    System.setOut(new PrintStream(bytes, true, StandardCharsets.UTF_8));
    try {
      property.run();
    } finally {
      System.setOut(was);
    }
    return bytes.toString(StandardCharsets.UTF_8);
  }

  @Test
  void stepsTheSpecAllowsPassAndPastItsConstantsLeaveTheModel() throws IOException {
    var spec = counter();
    var said =
        printed(
            () ->
                forAll(raising(counter -> counter.value++))
                    .unreachable("Reset", "no step resets the counter")
                    .seed(1)
                    .follows(spec));
    assertTrue(
        said.matches(
            "(?s)followed spec Counter graph sha256:[0-9a-f]{8} on 100 runs \\(TLC: 4 states, \\d"
                + " of 3 edges reached\\) · actions Inc \\d+ · Reset unreachable \\(no step resets"
                + " the counter\\) · left the model \\d+%\n  how sure: 0 of 100 runs failed, so"
                + " under 3% of runs drawn this way fail it \\(95% confidence\\)\n.*"),
        said);
  }

  @Test
  void aStepThatSilentlyDoesNothingIsCaught() throws IOException {
    var spec = counter();
    var failure =
        assertThrows(
            PropertyFailure.class, () -> forAll(raising(counter -> {})).seed(1).follows(spec));
    assertTrue(
        failure
            .getMessage()
            .matches(
                "(?s)does not follow spec Counter graph sha256:[0-9a-f]{8} \\(TLA\\+\\)\nstep 1 is"
                    + " not one spec Counter allows: inc\\(\\)\n  allowed x = 1\n  did     x = 0\n"
                    + ".*"),
        failure.getMessage());
  }

  @Test
  void anActionThatNeverComesUpFails() throws IOException {
    var spec = counter();
    var floor =
        assertThrows(
            AssertionError.class,
            () -> forAll(raising(counter -> counter.value++)).seed(1).follows(spec));
    assertTrue(
        floor.getMessage().startsWith("spec Counter's action Reset never came up in 100 runs"),
        floor.getMessage());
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

  /**
   * The counter's graph as TLC dumps it from the module io.proptastic.tla.Followed writes: every
   * edge labelled with that module's relation, each state's {@code last} naming its action.
   */
  private Path followedGraph() throws IOException {
    var graph =
        Files.readString(graph(true)).replaceAll("label=\"(Inc|Reset)\"", "label=\"FollowedNext\"");
    return Files.writeString(dir.resolve("followed.dot"), graph);
  }

  @Test
  void aGraphProptasticAddedLastToIsReadByItsLast() throws IOException {
    var followed =
        spec(
            "Counter",
            followedGraph(),
            (Counter counter) -> Map.of("x", counter.value),
            counter -> counter.value <= 2);
    var printed =
        printed(
            () ->
                forAll(raising(counter -> counter.value++))
                    .unreachable("Reset", "no step here resets")
                    .follows(followed));
    assertTrue(printed.contains("actions Inc "), printed);
    var dropped =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(raising(counter -> {}))
                    .seed(0x5eed)
                    .unreachable("Reset", "no step here resets")
                    .follows(followed));
    assertTrue(
        dropped.getMessage().contains("\nstep 1 is not one spec Counter allows: inc()"),
        dropped.getMessage());
  }

  @Test
  void aSpecNamedWithoutAPathIsReadFromWhereModelsGo() throws IOException {
    var tla = Files.createDirectories(dir.resolve("models/tla"));
    Files.move(graph(true), tla.resolve("Counter.dot"));
    System.setProperty(Setting.MODELS.property(), dir.resolve("models").toString());
    try {
      Spec<Counter> named =
          spec("Counter", counter -> Map.of("x", counter.value), counter -> counter.value <= 2);
      var printed =
          printed(
              () ->
                  forAll(raising(counter -> counter.value++))
                      .unreachable("Reset", "no step here resets")
                      .follows(named));
      assertTrue(printed.startsWith("followed spec Counter graph sha256:"), printed);
    } finally {
      System.clearProperty(Setting.MODELS.property());
    }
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

  @Test
  void tlcsValuesAreReadAsJavasOwn() {
    assertEquals(Map.of("A", "new", "B", 15L), TlaValue.read("(A :> \"new\" @@ B :> 15)"));
    assertEquals(List.of("Reserve", "B"), TlaValue.read("<<\"Reserve\", B>>"));
    assertEquals(Set.of(1L, 2L), TlaValue.read("{1, 2}"));
    assertEquals(Map.of("held", -1L, "open", true), TlaValue.read("[held |-> -1, open |-> TRUE]"));
    assertThrows(IllegalArgumentException.class, () -> TlaValue.read("<<1"));
  }
}
