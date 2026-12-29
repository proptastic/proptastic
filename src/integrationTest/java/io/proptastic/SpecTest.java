package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Setting;
import io.proptastic.core.Settings;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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

  private static final String LAST = "\\n/\\\\ last = <<\\\"%s\\\">>";

  /** TLC's dump of a counter from 0 to 2: Inc, and Reset, which no step here takes. */
  private Path graph(boolean last) throws IOException {
    var history = last ? LAST : "";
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
        printed(() ->
            forAll(raising(counter -> counter.value++))
                .unreachable("Reset", "no step resets the counter")
                .seed(1)
                .follows(spec));
    assertTrue(
        said.matches(
            "(?s)followed spec Counter graph sha256:[0-9a-f]{8} on 1,000 runs \\(TLC: 4 states, \\d"
                + " of 3 edges reached\\) · actions Inc [\\d,]+ · Reset unreachable \\(no step resets"
                + " the counter\\) · left the model \\d+%\n  how sure: 0 of 1,000 runs failed, so"
                + " under 0.3% of runs drawn this way fail it \\(95% confidence\\)\n.*"),
        said);
    // each run's own steps only: none run again for nondeterministic is counted
    var alone =
        printed(() ->
            forAll(raising(counter -> counter.value++))
                .unreachable("Reset", "no step resets the counter")
                .seed(1)
                .allow(Determinism.CHECK, "runs nothing again")
                .follows(spec));
    assertEquals(alone.lines().findFirst(), said.lines().findFirst());
    // a share of the steps that changed the state or left the model, so at most all of them
    var share = said.replaceAll("(?s).*left the model (\\d+)%.*", "$1");
    assertTrue(Integer.parseInt(share) <= 100, said);
  }

  /** What a shelf holds: how many of each good. */
  static final class Shelf {
    final Map<String, Integer> held = new java.util.HashMap<>();
  }

  /**
   * TLC prints a function with nothing in it as an empty sequence, {@code <<>>}, so a state whose
   * map starts empty is the spec's.
   */
  @Test
  void aMapThatStartsEmptyIsTheFunctionTlcPrintsAsAnEmptySequence() throws IOException {
    var graph =
        Files.write(
            dir.resolve("shelf.dot"),
            List.of(
                "strict digraph DiskGraph {",
                "1 [label=\"/\\\\ held = <<>>\\n/\\\\ last = <<\\\"Init\\\">>\",style = filled]",
                "1 -> 2 [label=\"Stock\",color=\"black\",fontcolor=\"black\"];",
                "2 [label=\"/\\\\ held = (A :> 1)\\n/\\\\ last = <<\\\"Stock\\\", (A :> 1)>>\"];",
                "2 -> 3 [label=\"Clear\",color=\"black\",fontcolor=\"black\"];",
                "3 [label=\"/\\\\ held = <<>>\\n/\\\\ last = <<\\\"Clear\\\", <<>>>>\"];",
                "3 -> 2 [label=\"Stock\",color=\"black\",fontcolor=\"black\"];",
                "}"));
    Spec<Shelf> spec = spec("Shelf", graph, shelf -> Map.of("held", shelf.held), shelf -> true);
    var steps =
        steps(Shelf::new)
            .step("stock", elements(Map.of("A", 1)), (shelf, goods) -> shelf.held.putAll(goods))
            .step(
                "clear",
                elements(Map.<String, Integer>of()),
                (shelf, goods) -> {
                  shelf.held.clear();
                  shelf.held.putAll(goods);
                });
    var said = printed(() -> forAll(steps).seed(1).follows(spec));
    assertTrue(said.contains("3 of 3 edges reached"), said);
  }

  /**
   * The run the corpus kept from an earlier failure is replayed first, and isn't claimed: the claim
   * is of the 100 tries asked for, not 101.
   */
  @Test
  void theClaimLeavesOutTheRunTheCorpusReplayed() throws IOException {
    var spec = counter();
    System.setProperty(Settings.CORPUS, dir.resolve("corpus").toString());
    System.setProperty(Settings.RECORD, "true");
    try {
      assertThrows(PropertyFailure.class, () -> following(spec, counter -> {}));
      System.clearProperty(Settings.RECORD);
      var said = printed(() -> following(spec, counter -> counter.value++));
      assertTrue(said.startsWith("followed spec Counter graph sha256:"), said);
      assertTrue(said.contains(" on 100 runs "), said);
      assertTrue(said.contains("how sure: 0 of 99 runs failed"), said);
    } finally {
      System.clearProperty(Settings.CORPUS);
      System.clearProperty(Settings.RECORD);
    }
  }

  private static void following(Spec<Counter> spec, Steps.Step0<Counter> inc) {
    forAll(raising(inc))
        .unreachable("Reset", "no step resets the counter")
        .seed(1)
        .tries(100)
        .follows(spec);
  }

  /** How many steps visiting every state of a ring of six takes, following its spec. */
  private int visiting(int walksAfter) throws IOException {
    var lines = new ArrayList<>(List.of("strict digraph DiskGraph {"));
    for (int x = 0; x < 6; x++) {
      var start = x == 0 ? ",style = filled" : "";
      lines.add("%d [label=\"/\\\\ x = %d%s\"%s]".formatted(x + 1, x, LAST.formatted("On"), start));
      lines.add("%d -> %d [label=\"On\",color=\"black\"];".formatted(x + 1, (x + 1) % 6 + 1));
    }
    lines.add("}");
    var file = Files.write(dir.resolve("ring.dot"), lines);
    var taken = new int[1];
    forAll(
            steps(Counter::new)
                .step(
                    "on",
                    counter -> {
                      taken[0]++;
                      counter.value = (counter.value + 1) % 6;
                    }))
        .inEveryState(counter -> counter.value)
        .walkingAfter(walksAfter)
        .follows(
            spec("Ring", file, (Counter counter) -> Map.of("x", counter.value), counter -> true));
    return taken[0];
  }

  /** The spec follows each run from its start, a step at a time, so none goes on for another. */
  @Test
  void noRunThatFollowsASpecWalksOn() throws IOException {
    assertEquals(visiting(Integer.MAX_VALUE), visiting(0));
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
        floor.getMessage().startsWith("spec Counter's action Reset never came up in 1,000 runs"),
        floor.getMessage());
    try (var events = Files.list(dir.resolve("events"))) {
      var event = Files.readString(events.findFirst().orElseThrow());
      assertTrue(event.contains("\"why\":\"outcomes\",\"names\":[\"Reset\"]"), event);
    }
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
        printed(() ->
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
          printed(() ->
              forAll(raising(counter -> counter.value++))
                  .unreachable("Reset", "no step here resets")
                  .follows(named));
      assertTrue(printed.startsWith("followed spec Counter graph sha256:"), printed);
    } finally {
      System.clearProperty(Setting.MODELS.property());
    }
  }
}
