package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.Events;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A draw the failure has no name for is said as which of how many, `value 2 of 3`, and the failure
 * ends with a line saying how to name it (decision 187). A lambda's draws are named by its
 * parameters, so the checks here are anonymous classes, whose parameters proptastic can't read.
 */
class DrawsWithNoNameTest {
  @TempDir Path dir;

  @BeforeEach
  void quietly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.DIR, dir.toString());
    System.setProperty(Settings.CORPUS, "off");
  }

  @AfterEach
  void asBefore() {
    for (var key : List.of(Settings.REPLAY, Settings.DIR, Settings.CORPUS, Events.SETTING)) {
      System.clearProperty(key);
    }
  }

  private static String report(Runnable property) {
    return assertThrows(PropertyFailure.class, property::run).report();
  }

  /** Fails whenever its first value, the cents, is 100 or more, whatever the other two are. */
  private static final Property3.Check<Integer, String, Integer> CENTS_UNDER_A_HUNDRED =
      new Property3.Check<>() {
        @Override
        public void check(Integer cents, String note, Integer count) {
          assertTrue(cents < 100);
        }
      };

  private static void centsNamedAlone() {
    forAll(
            integers().atLeast(0).atMost(1_000).named("cents"),
            strings(),
            integers().atLeast(0).atMost(9))
        .seed(0x5eedL)
        .check(CENTS_UNDER_A_HUNDRED);
  }

  @Test
  void aDrawWithNoNameIsWhichOfHowMany() {
    assertThat(report(DrawsWithNoNameTest::centsNamedAlone))
        .isEqualTo(
            """
            aDrawWithNoNameIsWhichOfHowMany failed after 2 tries (seed 0x5eed)
              shrunk counterexample: cents = 100, "", 0
                      fails for any: value 2 of 3, value 3 of 3
                             pin it: .example(/* cents */ 100, "", 0)
              ! value 2 of 3 has no name: name its domain with .named("…")\
            """);
  }

  @Test
  void theEventSaysWhichOfHowManyToo() throws Exception {
    // a gate can switch events off around the run; this test reads one
    System.setProperty(Events.SETTING, "true");
    report(DrawsWithNoNameTest::centsNamedAlone);
    var event =
        Files.readString(
            Events.file(
                dir, DrawsWithNoNameTest.class.getName() + "#theEventSaysWhichOfHowManyToo()"));
    assertThat(event).contains("\"failsForAny\":[\"value 2 of 3\",\"value 3 of 3\"]");
  }

  /** Fails when its first and last values are equal, whatever the note between them. */
  private static final Property3.Check<Integer, String, Integer> ENDS_DIFFER =
      new Property3.Check<>() {
        @Override
        public void check(Integer first, String note, Integer last) {
          assertTrue(!first.equals(last));
        }
      };

  @Test
  void theLineNamesTheDrawFailsForAnyNames() {
    assertThat(
            report(() ->
                forAll(integers().atLeast(0).atMost(9), strings(), integers().atLeast(0).atMost(9))
                    .seed(0x5eedL)
                    .check(ENDS_DIFFER)))
        .isEqualTo(
            """
            theLineNamesTheDrawFailsForAnyNames failed after 12 tries (seed 0x5eed)
              shrunk counterexample: 0, "", 0
                      fails for any: value 2 of 3
                             pin it: .example(0, "", 0)
              ! value 2 of 3 has no name: name its domain with .named("…")\
            """);
  }

  @Test
  void theLineNamesTheFirstDrawWithNoNameWhenFailsForAnyNamesOnlyNamedOnes() {
    var said =
        report(() ->
            forAll(
                    integers().atLeast(0).atMost(9),
                    strings().named("note"),
                    integers().atLeast(0).atMost(9))
                .seed(0x5eedL)
                .check(ENDS_DIFFER));
    assertThat(said)
        .contains("fails for any: note\n")
        .endsWith("\n  ! value 1 of 3 has no name: name its domain with .named(\"…\")");
  }

  @Test
  void theLineNamesTheFirstDrawWithNoNameThoughEachMattered() {
    var said =
        report(() ->
            forAll(integers().atLeast(0).atMost(9), integers().atLeast(0).atMost(9))
                .seed(0x5eedL)
                .check(
                    new Property2.Check<Integer, Integer>() {
                      @Override
                      public void check(Integer first, Integer second) {
                        assertTrue(!first.equals(second));
                      }
                    }));
    assertThat(said)
        .doesNotContain("fails for any")
        .endsWith("\n  ! value 1 of 2 has no name: name its domain with .named(\"…\")");
  }

  @Test
  void drawsWithNamesNeedNoLine() {
    var said =
        report(() ->
            forAll(integers().atLeast(0).atMost(1_000), strings())
                .seed(0x5eedL)
                .check((cents, note) -> assertTrue(cents < 100)));
    assertThat(said).contains("fails for any: note\n").doesNotContain("has no name");
  }

  @Test
  void oneDrawIsTheValueAndNeedsNoLine() {
    var said =
        report(() ->
            forAll(integers())
                .seed(0x5eedL)
                .check(
                    new Property1.Check<Integer>() {
                      @Override
                      public void check(Integer number) {
                        throw new AssertionError("always");
                      }
                    }));
    assertThat(said).contains("fails for any: the value").doesNotContain("has no name");
  }

  @Test
  void theSizesTableSaysWhichOfHowMany() {
    var said =
        report(() ->
            forAll(integers().atLeast(0).atMost(1_000).named("cents"), lists(integers()))
                .seed(0x5eedL)
                .check(
                    new Property2.Check<Integer, List<Integer>>() {
                      @Override
                      public void check(Integer cents, List<Integer> xs) {
                        classify(xs.isEmpty(), "empty");
                        assertTrue(cents < 100);
                      }
                    }));
    assertThat(said.substring(said.indexOf("\n\n  sizes")))
        .containsPattern("\n  value 2 of 2 +\\d+");
  }
}
