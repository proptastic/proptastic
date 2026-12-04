package io.proptastic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.Guides;
import io.proptastic.core.HowSure;
import io.proptastic.core.Setting;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What a follow says of itself: which version of the model, and how sure a pass is. */
class HowSureTest {
  @TempDir Path dir;

  @Test
  void noFailureInNTriesBoundsTheFailingShareNearThreeOverN() {
    assertEquals(0.0295, HowSure.bound(100), 0.0001);
    assertEquals(0.00299, HowSure.bound(1_000), 0.00001);
    assertEquals(0.95, HowSure.bound(1), 1e-9);
    // the rule of three: within a tenth of 3/n once n passes 30
    for (int passed = 30; passed <= 10_000; passed *= 3) {
      assertEquals(3.0 / passed, HowSure.bound(passed), 0.1 * 3.0 / passed);
    }
  }

  @Test
  void theShareIsRoundedUpSoUnderStaysTrue() {
    assertEquals("3", HowSure.percent(HowSure.bound(100)));
    assertEquals("0.3", HowSure.percent(HowSure.bound(1_000)));
    assertEquals("5.9", HowSure.percent(HowSure.bound(50)));
    assertEquals("95", HowSure.percent(HowSure.bound(1)));
    assertTrue(Double.parseDouble(HowSure.percent(0.0291)) >= 2.91);
  }

  @Test
  void theLineSaysTheBoundIsOfWhatWasDrawn() {
    assertEquals(
        Optional.of(
            "  how sure: 0 of 1,000 tries failed, so under 0.3% of inputs drawn this way fail it"
                + " (95% confidence)"),
        HowSure.line(1_000, HowSure.Unit.TRIES));
    assertEquals(
        Optional.of(
            "  how sure: 0 of 1 run failed, so under 95% of runs drawn this way fail it (95%"
                + " confidence)"),
        HowSure.line(1, HowSure.Unit.RUNS));
    assertEquals(Optional.empty(), HowSure.line(0, HowSure.Unit.TRIES));
  }

  @Test
  void theFirstLineInARunSaysWhereItsExplained() {
    Guides.newRun();
    var first = HowSure.told(100, HowSure.Unit.TRIES);
    assertEquals(
        "\n  how sure: 0 of 100 tries failed, so under 3% of inputs drawn this way fail it (95%"
            + " confidence)\n       why: "
            + Guides.HOW_SURE,
        first);
    assertEquals(
        "\n  how sure: 0 of 100 runs failed, so under 3% of runs drawn this way fail it (95%"
            + " confidence)",
        HowSure.told(100, HowSure.Unit.RUNS), "once a run");
    assertEquals("", HowSure.told(0, HowSure.Unit.TRIES), "no random try, no line to explain");
    Guides.newRun();
    assertEquals(first, HowSure.told(100, HowSure.Unit.TRIES));
  }

  @Test
  void theLongFormSaysWhatWasCountedAndHowTheBoundIsWorkedOut() {
    assertEquals(
        """
            the tries: 100, drawn at random, and none failed. Examples and corpus
              entries were chosen, not drawn, so they aren't counted.
            the bound: if 2.95% of inputs drawn this way failed, all 100 tries would
              pass only 5% of the time, and less often if more failed. So, at 95%
              confidence, under 2.95% fail, shown rounded up as 3%. That's
              1 - 0.05^(1/100), about 3/100: the rule of three.
            drawn this way: from this property's domains, which draw small values and
              each domain's edges most often. The bound says nothing of inputs they
              never draw, nor of how often real use meets any input.
            edge cases: a value outside the domains, or one they seldom draw, may never
              have been tried: widen them, or add it with .edges(…) or .example(…).
            shrinking: only runs after a failure, so it has no part in a pass.\
        """,
        String.join("\n", HowSure.explained(100, HowSure.Unit.TRIES)));
  }

  @Test
  void onThreadsTheLongFormSaysTheSchedulesWereSearched() {
    var lines = HowSure.explained(1, HowSure.Unit.THREADED_RUNS);
    var said = String.join("\n", lines);
    assertTrue(said.contains("    the runs: 1, drawn at random, each a sequence of steps"), said);
    assertTrue(said.contains("    the schedules: every schedule the first line names"), said);
    var unwrapped = String.join(" ", lines.stream().map(String::strip).toList());
    assertTrue(unwrapped.contains("the one run would pass only 5% of the time"), said);
    assertTrue(unwrapped.contains("That's 1 - 0.05^(1/1). "), "3/1 is no rule of three: " + said);
    assertTrue(said.contains("    edge cases: a step or an argument"), said);
    assertTrue(said.lines().allMatch(line -> line.length() <= 80), said);
  }

  @Test
  void explainAsksForTheLongFormUnderTheLine() {
    System.setProperty(Setting.EXPLAIN.property(), "1");
    try {
      Guides.newRun();
      var said = HowSure.told(1_000, HowSure.Unit.TRIES);
      assertTrue(
          said.startsWith(
              "\n  how sure: 0 of 1,000 tries failed, so under 0.3% of inputs drawn this way"
                  + " fail it (95% confidence)\n    the tries: 1,000, drawn at random,"),
          said);
      assertTrue(said.contains("under 0.299% fail, shown rounded up as 0.3%"), said);
      assertTrue(said.endsWith("\n       why: " + Guides.HOW_SURE), said);
    } finally {
      System.clearProperty(Setting.EXPLAIN.property());
    }
  }

  @Test
  void aLakePackagesVersionIsItsOwn() throws IOException {
    Files.writeString(
        dir.resolve("lakefile.toml"),
        """
        name = "trading"
        version = "0.1.0"

        [[lean_exe]]
        name = "trading"
        version = "9.9.9"
        """);
    assertEquals(Optional.of("0.1.0"), ModelVersion.lake(dir));
    Files.writeString(
        dir.resolve("lakefile.toml"), "name = \"t\"\n[[lean_exe]]\nversion = \"9\"\n");
    assertTrue(ModelVersion.lake(dir).orElseThrow().matches("sha256:[0-9a-f]{8}"));
    Files.delete(dir.resolve("lakefile.toml"));
    Files.writeString(dir.resolve("lakefile.lean"), "package t where\n  version := v!\"1.2.3\"\n");
    assertEquals(Optional.of("1.2.3"), ModelVersion.lake(dir));
  }

  @Test
  void aLakeProjectWithoutAVersionIsAHashOfItsSources() throws IOException {
    Files.writeString(dir.resolve("lakefile.toml"), "name = \"t\"\n");
    Files.writeString(dir.resolve("Trading.lean"), "def x := 1\n");
    Files.createDirectories(dir.resolve(".lake/build"));
    Files.writeString(dir.resolve(".lake/build/Built.lean"), "built\n");
    var before = ModelVersion.lake(dir).orElseThrow();
    Files.writeString(dir.resolve(".lake/build/Built.lean"), "built again\n");
    assertEquals(before, ModelVersion.lake(dir).orElseThrow(), "what Lake built isn't a source");
    Files.writeString(dir.resolve("Trading.lean"), "def x := 2\n");
    assertNotEquals(before, ModelVersion.lake(dir).orElseThrow());
    assertEquals(Optional.empty(), ModelVersion.lake(dir.resolve("nowhere")));
  }

  @Test
  void aSpecsVersionIsItsCommentElseAHashOfItsModulesAndConfig() throws IOException {
    var graph = Files.writeString(dir.resolve("Reserve.dot"), "strict digraph {}\n");
    Files.writeString(
        dir.resolve("Reserve.tla"), "---- MODULE Reserve ----\nEXTENDS Desk, Naturals\n");
    Files.writeString(dir.resolve("Desk.tla"), "---- MODULE Desk ----\n");
    Files.writeString(dir.resolve("Reserve.cfg"), "INIT Init\n");
    var before = ModelVersion.tla("Reserve", graph);
    assertTrue(before.matches("sha256:[0-9a-f]{8}"), before);
    Files.writeString(dir.resolve("Desk.tla"), "---- MODULE Desk ----\nX == 1\n");
    var extended = ModelVersion.tla("Reserve", graph);
    assertNotEquals(before, extended, "a module it extends is part of it");
    Files.writeString(dir.resolve("Reserve.cfg"), "INIT Init\nNEXT Next\n");
    assertNotEquals(extended, ModelVersion.tla("Reserve", graph), "so is its config");
    Files.writeString(
        dir.resolve("Reserve.tla"), "---- MODULE Reserve ----\n\\* version: 2.1.0\nEXTENDS Desk\n");
    assertEquals("2.1.0", ModelVersion.tla("Reserve", graph));
  }

  @Test
  void aGraphWithNoModuleBesideItIsItsOwnHash() throws IOException {
    var graph = Files.writeString(dir.resolve("counter.dot"), "strict digraph {}\n");
    assertTrue(
        ModelVersion.tla("Counter", graph).matches("graph sha256:[0-9a-f]{8}"),
        ModelVersion.tla("Counter", graph));
  }
}
