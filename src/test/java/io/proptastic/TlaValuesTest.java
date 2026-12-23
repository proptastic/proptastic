package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.Settings;
import io.proptastic.core.TlaValue;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * What a step the spec doesn't allow did to the spec's rules: the variables that differ from what
 * it allowed, and which of its config's invariants the code's state keeps, by TLC.
 *
 * <p>How values are compared and written as TLA+, with no TLC run; InvariantsTest, in the
 * integration tier, runs it.
 */
class TlaValuesTest {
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

  /** A string TLC prints with its quotes and backslashes escaped reads back as it was. */
  @Test
  void aStringReadsBackItsEscapedQuotesAndBackslashes() {
    assertEquals("say \"hi\" \\ bye", TlaValue.read("\"say \\\"hi\\\" \\\\ bye\""));
  }
}
