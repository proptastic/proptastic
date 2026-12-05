package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.Handle;
import io.proptastic.core.Pins;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import io.proptastic.core.Show;
import io.proptastic.core.Step;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Values steps keep, which later steps draw: how they're drawn, shrunk, printed and pinned. */
class HandlesTest {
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

  /** Boxes, each opened with a number of its own; filling one twice breaks it. */
  static final class Boxes {
    final List<int[]> opened = new ArrayList<>();
    int filledTwice;

    int[] open() {
      var box = new int[1];
      opened.add(box);
      return box;
    }

    void fill(int[] box, int amount) {
      if (box[0] > 0) {
        filledTwice++;
      }
      box[0] += amount;
    }
  }

  private static Steps<Boxes> boxes(Handles<int[]> boxes) {
    return steps(Boxes::new)
        .step("open", state -> boxes.keep(state.open()))
        .step("fill", boxes, integers().atLeast(1).atMost(9), Boxes::fill)
        .invariant("no box is filled twice", state -> state.filledTwice == 0);
  }

  @Test
  void aStepUsesTheValueAnEarlierStepKeptAndShrinksToTheFewest() {
    Handles<int[]> made = handles("box");
    var message =
        assertThrows(PropertyFailure.class, () -> forAll(boxes(made)).seed(1).check()).getMessage();
    assertTrue(
        message.startsWith(
            "invariant \"no box is filled twice\" broke after step 3: fill(box1, 1)"),
        message);
    assertTrue(
        message.contains(
            "  shrunk steps:\n    1. var box1 = open()\n    2. fill(box1, 1)\n    3. fill(box1, 1)\n"),
        message);
    assertTrue(
        message.contains(
            ".example(step(\"open\"), step(\"fill\", handle(\"box\", 1), 1), step(\"fill\","
                + " handle(\"box\", 1), 1))"),
        message);
  }

  /** Whatever the seed, shrinking leaves one box: a second's open and fills go, or rebind. */
  @Test
  void shrinkingKeepsEveryStepsHandleOneTheRunKept() {
    Handles<int[]> made = handles("box");
    for (long each = 1; each <= 20; each++) {
      long seed = each;
      var message =
          assertThrows(PropertyFailure.class, () -> forAll(boxes(made)).seed(seed).check())
              .getMessage();
      assertTrue(message.contains("    1. var box1 = open()\n"), message);
      assertFalse(message.contains("box2"), message);
    }
  }

  @Test
  void thePinReplaysTheHandlesByTheirNumbers() {
    Handles<int[]> made = handles("box");
    var message =
        assertThrows(
                PropertyFailure.class,
                () ->
                    forAll(boxes(made))
                        .example(
                            step("open"),
                            step("open"),
                            step("fill", handle("box", 2), 5),
                            step("fill", handle("box", 2), 5))
                        .tries(0)
                        .check())
            .getMessage();
    assertTrue(message.contains("failed on example 1 of 1"), message);
    assertTrue(message.contains("    2. var box2 = open()\n    3. fill(box2, 5)\n"), message);
  }

  @Test
  void aStepWithNoHandleToDrawIsSkipped() {
    Handles<int[]> made = handles("box");
    forAll(boxes(made)).example(step("fill", handle("box", 1), 5), step("open")).tries(0).check();
  }

  @Test
  void aDroppedHandleIsDrawnNoMore() {
    Handles<int[]> made = handles("box");
    var steps =
        steps(Boxes::new)
            .step("open", state -> made.keep(state.open()))
            .step("fill", made, integers().atLeast(1).atMost(9), Boxes::fill)
            .step("close", made, (state, box) -> made.drop(box))
            .invariant("no box is filled after it's closed", state -> state.filledTwice == 0);
    // closed after its first fill, a box is never filled again, so nothing is filled twice
    forAll(steps)
        .example(
            step("open"),
            step("fill", handle("box", 1), 1),
            step("close", handle("box", 1)),
            step("fill", handle("box", 1), 1))
        .tries(0)
        .check();
  }

  @Test
  void keepAndDropOutsideAStepDoNothing() {
    Handles<String> names = handles("name");
    assertEquals("alice", names.keep("alice"));
    names.drop("alice");
  }

  @Test
  void handlesAreNamedAsAWordANumberCanFollow() {
    for (var name : List.of("", "1st", "account2", "an account")) {
      var refused = assertThrows(IllegalArgumentException.class, () -> handles(name));
      assertTrue(refused.getMessage().startsWith("handles are named as a word"), name);
    }
  }

  @Test
  void aStepThatKeepsSeveralSaysWhich() {
    var step =
        new Step(
            "open", List.of(), Pins.BY_NAME, List.of(new Handle("box", 1), new Handle("box", 2)));
    assertEquals("open()  // keeps box1, box2", Show.anywhere().value(step));
  }

  /** A generated step pins a handle by the reference its step builder generated: {@code box(1)}. */
  @Test
  void aGeneratedStepPinsAHandleByItsReference() {
    var pins = new Pins("bank.BoxingStep", Set.of("fill"), Set.of("box"));
    var typed = new Step("fill", List.of(new Handle("box", 1), 5), pins);
    var byName = new Step("empty", List.of(new Handle("box", 1)), pins);
    var unnamed = new Step("empty", List.of(new Handle("crate", 1)), pins);
    assertEquals(
        ".example(fill(box(1), 5), step(\"empty\", box(1)), step(\"empty\", handle(\"crate\", 1)))",
        Show.anywhere().example(new Object[] {typed, byName, unnamed}, 100).orElseThrow());
    assertEquals(Optional.of("bank.BoxingStep"), typed.imports());
    assertEquals(Optional.of("bank.BoxingStep"), byName.imports());
    assertEquals(Optional.empty(), unnamed.imports());
  }

  /**
   * A run of generated steps notes the import its pin needs; a hand-written step among them pins by
   * name, its handle by the generated reference.
   */
  @Test
  void aPinOfGeneratedStepsSaysWhatToImport() {
    Handles<int[]> made = handles("box");
    var pins = new Pins("bank.BoxingStep", Set.of("open"), Set.of("box"));
    var generated =
        new Steps<Boxes>(Boxes::new, pins)
            .step("open", state -> made.keep(state.open()))
            .step("fill", made, integers().atLeast(1).atMost(9), Boxes::fill)
            .invariant("no box is filled twice", state -> state.filledTwice == 0);
    var message =
        assertThrows(PropertyFailure.class, () -> forAll(generated).seed(1).check()).getMessage();
    assertTrue(
        message.contains(
            """
                  pin it:
                    .example(open(), step("fill", box(1), 1), step("fill", box(1), 1))
                    // import static bank.BoxingStep.*\
                """),
        message);
    assertFalse(message.contains("typed pins come from"), message);
  }
}
