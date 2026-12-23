package io.proptastic.tla;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The module proptastic writes so a test can follow a spec written without {@code last}. */
class FollowedTest {
  private static final String CONFIG = "CONSTANTS\n    Orders = {A, B}\nINIT Init\nNEXT Next\n";

  /** A desk's spec, its Next a bulleted list inside another, as people write them. */
  private static final String DESK =
      """
      ---- MODULE Desk ----
      \\* The desk, as designed: no history variable.
      VARIABLES position, status
      Init == position = 80 /\\ status = [o \\in Orders |-> "new"]
      Reserve(o) == status[o] = "new" /\\ status' = [status EXCEPT ![o] = "approved"]
                    /\\ UNCHANGED position
      Execute(o) == status[o] = "approved" /\\ position' = position + 15
                    /\\ status' = [status EXCEPT ![o] = "done"]
      Audit == UNCHANGED <<position, status>>
      Next == \\/ \\E o \\in Orders : \\/ Reserve(o)
                                   \\/ Execute(o)  (* a comment \\/ Ignored(o) *)
              \\/ Audit
      ====
      """;

  @Test
  void eachActionRecordsItselfAndItsArguments() {
    var written = Followed.of(DESK, CONFIG);
    assertTrue(written.added());
    assertEquals("DeskFollowed", written.name());
    assertEquals(
        """
        ---- MODULE DeskFollowed ----
        \\* Written by proptastic: spec Desk, as checked for a stateful test.
        EXTENDS Desk

        VARIABLE last

        FollowedInit == Init /\\ last = <<"Init">>

        FollowedNext == ((\\E o \\in Orders : ((Reserve(o) /\\ last' = <<"Reserve", o>>) \\/ \
        (Execute(o) /\\ last' = <<"Execute", o>>))) \\/ (Audit /\\ last' = <<"Audit">>))
        ====
        """,
        written.module());
    assertEquals(
        "CONSTANTS\n    Orders = {A, B}\nINIT FollowedInit\nNEXT FollowedNext\n", written.config());
    assertEquals(java.util.List.of("Reserve", "Execute", "Audit"), written.actions());
  }

  /** A Next that runs to the end of a module with no closing line is all of the rest. */
  @Test
  void aNextThatEndsTheModuleIsReadToItsEnd() {
    var unclosed =
        """
        ---- MODULE Desk ----
        VARIABLES position, status
        Init == position = 80 /\\ status = [o \\in Orders |-> "new"]
        Audit == UNCHANGED <<position, status>>
        Next == Audit
        """;
    assertEquals(java.util.List.of("Audit"), Followed.of(unclosed, CONFIG).actions());
  }

  @Test
  void theGraphsModuleStopsTlcPastTenThousandStates() {
    var graph = Followed.graph(Followed.of(DESK, CONFIG));
    assertEquals("DeskGraph", graph.name());
    assertEquals(
        """
        ---- MODULE DeskGraph ----
        \\* Written by proptastic: spec Desk's graph, dumped only up to 10,000 states.
        EXTENDS DeskFollowed

        FollowedTLC == INSTANCE TLC

        FollowedStates == FollowedTLC!TLCGet("distinct") <= 10000
        ====
        """,
        graph.module());
    assertEquals(
        """
        CONSTANTS
            Orders = {A, B}
        INIT FollowedInit
        NEXT FollowedNext
        INVARIANT FollowedStates
        """,
        graph.config());
  }

  @Test
  void aSpecThatKeepsLastIsCheckedAsItIs() {
    var spec = DESK.replace("VARIABLES position, status", "VARIABLES position, last, status");
    var written = Followed.of(spec, CONFIG);
    assertFalse(written.added());
    assertEquals(CONFIG, written.config());
    assertEquals(java.util.List.of(), written.actions());
    assertEquals(
        """
        ---- MODULE DeskFollowed ----
        \\* Written by proptastic: spec Desk, as checked for a stateful test.
        EXTENDS Desk

        ====
        """,
        written.module());
  }

  @Test
  void aBulletEndsAtItsColumnNotAtTheEnd() {
    var spec =
        """
        ---- MODULE Two ----
        VARIABLE x
        Init == x = 0
        Next ==
          \\/ \\E n \\in {1, 2} :
               \\/ Up(n)
               \\/ Down(n)
          \\/ Reset
        ====
        """;
    var followed = Followed.of(spec, CONFIG).module();
    assertTrue(
        followed.contains(
            "FollowedNext == ((\\E n \\in {1, 2} : ((Up(n) /\\ last' = <<\"Up\", n>>) \\/"
                + " (Down(n) /\\ last' = <<\"Down\", n>>))) \\/ (Reset /\\ last' ="
                + " <<\"Reset\">>))"),
        followed);
  }

  @Test
  void aNextOfAnyOtherShapeIsRefusedSayingWhere() {
    var spec = DESK.replace("\\/ Audit", "\\/ UNCHANGED position");
    var refused = assertThrows(NotFollowable.class, () -> Followed.of(spec, CONFIG));
    assertEquals(
        "Next has `UNCHANGED` at line 12, where it can have only actions joined by \\/, each"
            + " perhaps under \\E",
        refused.getMessage());
    var conjunction = DESK.replace("\\/ Audit", "\\/ Audit /\\ position > 0");
    assertThrows(NotFollowable.class, () -> Followed.of(conjunction, CONFIG));
  }

  @Test
  void aConfigThatNamesASpecificationIsRefused() {
    var refused =
        assertThrows(
            NotFollowable.class, () -> Followed.of(DESK, "SPECIFICATION Spec\nINVARIANT Ok\n"));
    assertTrue(refused.getMessage().startsWith("the config names a SPECIFICATION"));
    assertThrows(NotFollowable.class, () -> Followed.of(DESK, "INIT Init\n"));
  }

  @Test
  void aNameProptasticAddsIsRefused() {
    var spec = DESK.replace("Audit ==", "FollowedNext == TRUE\nAudit ==");
    var refused = assertThrows(NotFollowable.class, () -> Followed.of(spec, CONFIG));
    assertTrue(refused.getMessage().contains("`FollowedNext`"), refused.getMessage());
    var traced = DESK.replace("Audit ==", "TracedSteps == TRUE\nAudit ==");
    assertThrows(NotFollowable.class, () -> Followed.of(traced, CONFIG));
  }

  @Test
  void aSpecWithoutAModuleOrNextIsRefused() {
    assertThrows(NotFollowable.class, () -> Followed.of("VARIABLE x\n", CONFIG));
    var noNext = DESK.replace("Next ==", "Step ==");
    assertThrows(NotFollowable.class, () -> Followed.of(noNext, CONFIG));
  }

  @Test
  void itsMainWritesTheModuleAndConfig(@TempDir Path dir) throws Exception {
    var spec = Files.writeString(dir.resolve("Desk.tla"), DESK);
    var config = Files.writeString(dir.resolve("desk.cfg"), CONFIG);
    var out = dir.resolve("out");
    Followed.main(new String[] {spec.toString(), config.toString(), out.toString()});
    assertTrue(Files.readString(out.resolve("DeskFollowed.tla")).contains("FollowedNext =="));
    assertTrue(Files.readString(out.resolve("DeskFollowed.cfg")).contains("NEXT FollowedNext"));
    assertTrue(Files.readString(out.resolve("DeskGraph.tla")).contains("EXTENDS DeskFollowed"));
    assertTrue(Files.readString(out.resolve("DeskGraph.cfg")).contains("FollowedStates"));
    assertThrows(IllegalArgumentException.class, () -> Followed.main(new String[0]));
  }
}
