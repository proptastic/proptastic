package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Setting;
import io.proptastic.core.Settings;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * What a step the spec doesn't allow did to the spec's rules: the variables that differ from what
 * it allowed, and which of its config's invariants the code's state keeps, by TLC.
 */
class InvariantsTest {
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

  /** The counter from 0 to 2 as TLC dumps it, beside {@code module} and {@code config} if given. */
  private Path graph(String directory, String module, String config) throws IOException {
    var at = Files.createDirectories(dir.resolve(directory));
    if (!module.isEmpty()) {
      Files.writeString(at.resolve("Counter.tla"), module);
      Files.writeString(at.resolve("Counter.cfg"), config);
    }
    var lines =
        List.of(
            "strict digraph DiskGraph {",
            "1 [label=\"/\\\\ x = 0\\n/\\\\ last = <<\\\"Init\\\">>\",style = filled]",
            "1 -> 2 [label=\"Inc\",color=\"black\",fontcolor=\"black\"];",
            "2 [label=\"/\\\\ x = 1\\n/\\\\ last = <<\\\"Inc\\\">>\"];",
            "2 -> 3 [label=\"Inc\",color=\"black\",fontcolor=\"black\"];",
            "3 [label=\"/\\\\ x = 2\\n/\\\\ last = <<\\\"Inc\\\">>\"];",
            "}");
    return Files.write(at.resolve("Counter.dot"), lines);
  }

  private static final String MODULE =
      """
      ---- MODULE Counter ----
      EXTENDS Naturals
      CONSTANT Most
      VARIABLE x
      Init == x = 0
      Next == x' = x + 1
      \\* The count stays within Most.
      Small == x <= Most
      Natural ==
        x \\in Nat
      ====
      """;

  private static final String CONFIG =
      """
      CONSTANT Most = 1  \\* the most x reaches
      INIT Init
      NEXT Next
      INVARIANTS Small
        Natural
      """;

  /** Following {@code graph}, raising the count by {@code by} on each step; the failure it says. */
  private static String failed(Path graph, int by, Predicate<Counter> within) {
    var spec = spec("Counter", graph, (Counter counter) -> Map.of("x", counter.value), within);
    var steps = steps(Counter::new).step("inc", counter -> counter.value += by);
    return assertThrows(PropertyFailure.class, () -> forAll(steps).seed(1).follows(spec))
        .getMessage();
  }

  @Test
  void aStepSaysWhatDiffersFromWhatTheSpecAllowed() throws IOException {
    var graph = graph("bare", "", "");
    var twice = failed(graph, 2, counter -> true);
    assertTrue(twice.contains("\n  allowed x = 1\n  did     x = 2\n  differs x 1 → 2\n"), twice);
    assertFalse(twice.contains("invariant"), twice);
    var past = failed(graph, 1, counter -> true);
    assertTrue(
        past.contains(
            """

              allowed nothing: the spec has no such step here
              did     x = 3
              changed x 2 → 3
            """),
        past);
  }

  @Test
  void theCodesStateIsCheckedAgainstTheConfigsInvariants() throws IOException {
    var said = failed(graph("checked", MODULE, CONFIG), 2, counter -> true);
    assertTrue(
        said.contains(
            """

              differs x 1 → 2
              breaks  invariant Small: x <= Most, with x = 2, Most = 1
              keeps   invariant Natural
            """),
        said);
  }

  @Test
  void stateTheInvariantsKeepSaysSo() throws IOException {
    var config = CONFIG.replace("Most = 1", "Most = 5");
    var said = failed(graph("kept", MODULE, config), 2, counter -> true);
    assertTrue(said.contains("\n  keeps   invariants Small, Natural\n"), said);
  }

  @Test
  void withoutTlcTheyArentChecked() throws IOException {
    var graph = graph("unset", MODULE, CONFIG);
    var tlc = System.clearProperty(Setting.TLC.property());
    try {
      var said = failed(graph, 2, counter -> true);
      assertTrue(
          said.contains(
              "\n  invariants Small, Natural not checked: set PROPTASTIC_TLC to TLC's"
                  + " tla2tools.jar\n"),
          said);
    } finally {
      System.setProperty(Setting.TLC.property(), tlc);
    }
  }

  @Test
  void aMutantsRunDoesntRunTlc() throws IOException {
    var graph = graph("mutant", MODULE, CONFIG);
    System.setProperty(Setting.MUTANT.property(), "m1");
    try {
      var said = failed(graph, 2, counter -> true);
      assertFalse(said.contains("invariant"), said);
    } finally {
      System.clearProperty(Setting.MUTANT.property());
    }
  }

  @Test
  void whatTlcCantEvaluateIsSaidNotChecked() throws IOException {
    var module = MODULE.replace("====", "Indexed == x[1] = 0\n====");
    var said =
        failed(
            graph("wrong", module, "CONSTANT Most = 1\nINVARIANT Indexed\n"), 2, counter -> true);
    assertTrue(said.contains("\n  invariants Indexed not checked: TLC said "), said);
  }

  @Test
  void aVariableTheStepsDontNameLeavesThemUnchecked() throws IOException {
    var module = MODULE.replace("VARIABLE x", "VARIABLES x, y").replace("x = 0", "x = 0 /\\ y = 0");
    var graph = graph("partial", module, CONFIG);
    Files.writeString(
        graph, Files.readString(graph).replace("\\n/\\\\ last", "\\n/\\\\ y = 0\\n/\\\\ last"));
    var said = failed(graph, 2, counter -> true);
    assertTrue(
        said.contains(
            "\n  invariants Small, Natural not checked: the steps don't name y, which TLC needs\n"),
        said);
  }

  @Test
  void aSpecThatKeepsLastItselfIsGivenTheStepsLast() throws IOException {
    var module =
        MODULE
            .replace("VARIABLE x", "VARIABLES x, last")
            .replace("====", "Recorded == last = <<\"Inc\">>\n====");
    var said =
        failed(
            graph("last", module, "CONSTANT Most = 1\nINVARIANT Recorded\n"), 2, counter -> true);
    assertTrue(said.contains("\n  keeps   invariant Recorded\n"), said);
  }

  @Test
  void differencesGoDownToTheValueThatDiffers() {
    var allowed = new TreeMap<String, Object>();
    allowed.put("status", new TreeMap<>(Map.of("A", "new", "B", "rejected")));
    allowed.put("queue", List.of(1L, 2L));
    allowed.put("held", Set.of(1L));
    var did = new TreeMap<String, Object>();
    did.put("status", new TreeMap<>(Map.of("A", "new", "B", "approved")));
    did.put("queue", List.of(1L, 3L));
    did.put("held", Set.of(1L, 2L));
    assertEquals(
        List.of("held [1] → [1, 2]", "queue[2] 2 → 3", "status[B] rejected → approved"),
        Differences.between(allowed, did).stream()
            .map(said -> said.replace("[2, 1]", "[1, 2]"))
            .toList());
    assertEquals(
        List.of("queue [1] → [1, 2]"),
        Differences.between(Map.of("queue", List.of(1L)), Map.of("queue", List.of(1L, 2L))));
  }

  @Test
  void aValueIsWrittenBackAsTlaPlus() {
    var text = new TlaText(Set.of("A", "B"));
    var function = new LinkedHashMap<String, Object>();
    function.put("A", "new");
    function.put("2", true);
    assertEquals("(A :> \"new\" @@ 2 :> TRUE)", text.of(function));
    assertEquals("<<A, \"a \\\"b\\\"\", 3>>", text.of(List.of("A", "a \"b\"", 3L)));
    assertEquals("{FALSE}", text.of(Set.of(false)));
    assertEquals("[key \\in {} |-> 0]", text.of(Map.of()));
    assertThrows(IllegalArgumentException.class, () -> text.of(2.5));
  }
}
