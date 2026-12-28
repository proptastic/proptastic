package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.Events;
import io.proptastic.core.Setting;
import io.proptastic.core.Settings;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * require: a run fails when a label is surely rarer than asked, passes when it surely isn't, and
 * says it's incomplete when it can't tell (decisions 45 and 107).
 */
class RequireTest {
  /**
   * "two" comes up about one try in four: well clear of 10%, but a hundred tries don't make that
   * sure to one in a billion, so the run draws on, and 400 do.
   */
  @Test
  void aShareAtLeastTheOneAskedForPasses() {
    var tries = new AtomicInteger();
    forAll(integers().atLeast(1).atMost(4))
        .seed(0x5eedL)
        .allow("nondeterministic", "counts its checks")
        .check(number -> {
          tries.incrementAndGet();
          require(10, number == 2, "two");
        });
    assertThat(tries).hasValue(400);
  }

  @Test
  void aShareSurelyBelowTheOneAskedForFails() {
    var failure =
        assertThrows(
            AssertionError.class,
            () ->
                forAll(integers().atLeast(1).atMost(1_000))
                    .seed(0x5eedL)
                    .check(number -> require(10, number == 500, "five hundred")));
    assertThat(failure.getMessage())
        .contains("covered too little in ")
        .contains("too rare: \"five hundred\" in ")
        .contains(", needs 10%")
        .contains("five hundred");
  }

  /**
   * A share too rare says how to draw it more often, or to check one input of it every run as an
   * example; never with a seed, which stops drawing the case once any domain changes.
   */
  @Test
  void aShareTooRareSaysHowToDrawItOrKeepAnExample() {
    var failure =
        assertThrows(
            AssertionError.class,
            () ->
                forAll(integers().atLeast(1).atMost(1_000))
                    .seed(0x5eedL)
                    .check(number -> require(10, number == 500, "five hundred")));
    assertThat(failure.getMessage())
        .contains(
            "\n  ! draw it more often: weighted(…), .edges(…), averageSize(…) or a domain of its"
                + " own\n    or check one input you know every run: .example(…), in place of"
                + " require\n")
        .doesNotContain(".seed(");
  }

  /**
   * One try in 11 is about 9.1%, a hair above the threshold of 9%: the run draws more, up to 64
   * times as many, can't tell, and says so under the pass: incomplete, never a silent pass.
   */
  @Test
  void aShareAtTheThresholdDrawsUpToTheCapThenIsIncomplete() {
    var tries = new AtomicInteger();
    var printed =
        printed(() ->
            forAll(booleans())
                .seed(0x5eedL)
                .allow("nondeterministic", "counts its checks")
                .check(flag -> require(10, tries.incrementAndGet() % 11 == 0, "one in eleven")));
    assertThat(tries).hasValue(6_400);
    assertThat(printed)
        .startsWith(
            "aShareAtTheThresholdDrawsUpToTheCapThenIsIncomplete passed, but its coverage is"
                + " incomplete after 6,400 tries (seed 0x5eed)\n"
                + "  incomplete: \"one in eleven\" in 581 of 6,400 tries (9.08%), needs 10%\n"
                + "     leaning: neither way yet; a call needs 1 in 1,000,000,000\n")
        .contains(
            "\n  ! more tries settle it, .tries(…), and so does drawing it more often:"
                + " weighted(…), .edges(…),\n    averageSize(…), or a share asked for that the"
                + " tries clear\n  ! PROPTASTIC_INCOMPLETE=fail fails the property on it, as for"
                + " CI");
  }

  /** The pass's event says which labels are incomplete, and how sure the run got. */
  @Test
  void anIncompleteShareIsInThePassEvent(@TempDir Path dir) throws IOException {
    var tries = new AtomicInteger();
    var was = System.getProperty(Settings.DIR);
    System.setProperty(Settings.DIR, dir.toString());
    // a gate can switch events off around the run; this test reads one
    System.setProperty(Events.SETTING, "true");
    try {
      printed(() ->
          forAll(booleans())
              .seed(0x5eedL)
              .check(flag -> require(10, tries.incrementAndGet() % 11 == 0, "one in eleven")));
    } finally {
      System.clearProperty(Events.SETTING);
      if (was == null) {
        System.clearProperty(Settings.DIR);
      } else {
        System.setProperty(Settings.DIR, was);
      }
    }
    var event =
        Files.readString(
            Events.file(
                dir,
                RequireTest.class.getName()
                    + "#anIncompleteShareIsInThePassEvent(java.nio.file.Path)"));
    assertThat(event)
        .contains("\"reason\":\"property-passed\"")
        .contains(
            "\"incomplete\":[{\"label\":\"one in eleven\",\"held\":581,\"tries\":6400,"
                + "\"needs\":10.0,\"leans\":\"neither\",\"chance\":1.0,\"certainty\":1.0E-9}]");
  }

  /** With {@code PROPTASTIC_INCOMPLETE=fail}, the same share fails the property, for CI. */
  @Test
  void anIncompleteShareFailsWhenAsked() {
    var tries = new AtomicInteger();
    System.setProperty(Setting.INCOMPLETE.property(), "fail");
    try {
      var failure =
          assertThrows(
              AssertionError.class,
              () ->
                  forAll(booleans())
                      .seed(0x5eedL)
                      .check(
                          flag -> require(10, tries.incrementAndGet() % 11 == 0, "one in eleven")));
      assertThat(failure.getMessage())
          .startsWith(
              "anIncompleteShareFailsWhenAsked failed: its coverage is incomplete after 6,400"
                  + " tries (seed 0x5eed)\n"
                  + "  incomplete: \"one in eleven\" in 581 of 6,400 tries (9.08%), needs 10%\n"
                  + "     leaning: neither way yet; a call needs 1 in 1,000,000,000\n")
          .contains("\n  classify ")
          .doesNotContain("PROPTASTIC_INCOMPLETE=fail");
    } finally {
      System.clearProperty(Setting.INCOMPLETE.property());
    }
  }

  /** Asked to fail on an incomplete label, a run with none passes, and prints nothing of it. */
  @Test
  void aShareThatsSureIsNeverIncomplete() {
    System.setProperty(Setting.INCOMPLETE.property(), "fail");
    try {
      var said =
          printed(() ->
              forAll(integers().atLeast(1).atMost(4))
                  .seed(0x5eedL)
                  .check(number -> require(10, number == 2, "two")));
      assertThat(said).doesNotContain("incomplete");
    } finally {
      System.clearProperty(Setting.INCOMPLETE.property());
    }
  }

  /** A share surely too rare ends the run, though another is still unsure and would draw more. */
  @Test
  void aShareSurelyTooRareEndsTheRunWhileAnotherIsUnsure() {
    var tries = new AtomicInteger();
    var failure =
        assertThrows(
            AssertionError.class,
            () ->
                forAll(booleans())
                    .seed(0x5eedL)
                    .allow("nondeterministic", "counts its checks")
                    .check(flag -> {
                      require(10, tries.incrementAndGet() % 11 == 0, "one in eleven");
                      require(10, false, "never");
                    }));
    assertThat(failure.getMessage()).contains("too rare: \"never\" in 0 of 400 tries");
    assertThat(tries).hasValue(400);
  }

  /** A certainty a person loosens is told sooner: the same share, far fewer tries. */
  @Test
  void aLooserCertaintyIsToldSooner() {
    var tries = new AtomicInteger();
    System.setProperty(Setting.CERTAINTY.property(), "0.05");
    try {
      forAll(booleans())
          .seed(0x5eedL)
          .allow("nondeterministic", "counts its checks")
          .check(flag -> require(10, tries.incrementAndGet() % 5 == 0, "one in five"));
    } finally {
      System.clearProperty(Setting.CERTAINTY.property());
    }
    assertThat(tries).hasValue(100);
  }

  /** What {@code run} prints to standard output. */
  private static String printed(Runnable run) {
    var was = System.out;
    var out = new ByteArrayOutputStream();
    System.setOut(new PrintStream(out, true, StandardCharsets.UTF_8));
    try {
      run.run();
    } finally {
      System.setOut(was);
    }
    return out.toString(StandardCharsets.UTF_8);
  }

  @Test
  void oneLabelAsksForOneShare() {
    assertThatThrownBy(() ->
            forAll(booleans())
                .check(flag -> {
                  require(10, flag, "set");
                  require(20, flag, "set");
                }))
        .hasRootCauseInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void aShareIsAbove0AndAtMost100() {
    assertThatThrownBy(() -> require(0, true, "none")).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> require(101, true, "all"))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
