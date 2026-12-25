package io.proptastic;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.GradleWorker;
import io.proptastic.core.Guides;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Setting;
import io.proptastic.core.Settings;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A property that follows a model: the model's answer, the floor, and what a pass says. */
class FollowsTest {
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

  /** What {@code property} printed while it ran. */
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

  private static Property3<Long, Long, Long> desks() {
    return forAll(
            longs().atLeast(0).atMost(100),
            longs().atLeast(1).atMost(20),
            longs().atLeast(-2).atMost(2))
        .seed(0x5eed);
  }

  @Test
  void aThreeValueExampleIsntFollowed() {
    var three = forAll(integers()).example(1, 2, 3);
    var refused =
        assertThrows(
            IllegalStateException.class, () -> three.follows(command("true"), number -> null));
    assertEquals(
        "an example of three values, .example(a, b, c), is for checkEquals() and"
            + " checkOrdering(…): .follows(…) draws one, pinned as .example(a)",
        refused.getMessage());
  }

  @Test
  void codeThatFollowsTheModelPassesAndSaysWhatItChecked() {
    // The guide's line is printed once a run, after whichever pass comes first; HowSureTest holds
    // it. Pointed to already here, so this claim reads the same alone or among other tests.
    Guides.once(Guides.HOW_SURE);
    var said =
        printed(() ->
            forAll(
                    longs().atLeast(0).atMost(100),
                    longs().atLeast(1).atMost(20),
                    longs().atLeast(0).atMost(120))
                .seed(0x5eed)
                .follows(
                    ReserveModel.started(), (held, quantity, limit) -> held + quantity <= limit));
    assertTrue(
        said.matches(
            "(?s)followed model Desk.reserve on 100 tries \\(command; proved reserve_keeps_within\\)"
                + " · outcomes approved \\d+ · rejected \\d+\\n  how sure: 0 of 100 tries failed,"
                + " so under 3% of inputs drawn this way fail it \\(95% confidence\\)\\n"),
        said);
  }

  /** A targeted try changes the best one so far, so says nothing of inputs drawn at random. */
  @Test
  void howSureCountsNoTargetedTry() {
    var said =
        printed(() ->
            forAll(
                    longs().atLeast(0).atMost(100),
                    longs().atLeast(1).atMost(20),
                    longs().atLeast(0).atMost(120))
                .seed(0x5eed)
                .follows(
                    ReserveModel.started(),
                    (held, quantity, limit) -> {
                      target(held, "held");
                      return held + quantity <= limit;
                    }));
    var random = Pattern.compile("on 100 tries .*\\n  how sure: 0 of (\\d+) tries").matcher(said);
    assertTrue(random.find(), said);
    assertTrue(Integer.parseInt(random.group(1)) < 100, said);
  }

  @Test
  void aLeanModelNamedWithoutAPathIsTheProgramLakeBuiltWhereModelsGo() {
    System.setProperty(Setting.MODELS.property(), dir.resolve("models").toString());
    System.setProperty(Setting.MODEL_UNAVAILABLE_SKIP.property(), "off");
    try {
      var unbuilt =
          assertThrows(
              IllegalStateException.class,
              () -> desks().follows(lean("TradingDesk"), (held, quantity, slack) -> true));
      var lean = dir.resolve("models").resolve("lean");
      assertEquals(
          "couldn't start the model %s: run `lake build` in %s"
              .formatted(lean.resolve(".lake/build/bin/trading-desk"), lean),
          unbuilt.getMessage());
    } finally {
      System.clearProperty(Setting.MODELS.property());
      System.clearProperty(Setting.MODEL_UNAVAILABLE_SKIP.property());
    }
  }

  @Test
  void codeThatDoesntShrinksToWhereItDiffers() {
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                desks()
                    .follows(
                        ReserveModel.started(),
                        (held, quantity, slack) -> {
                          // the limit drawn beside what's held, so the edge comes up
                          return held + quantity < held + quantity + slack;
                        }));
    var message = failure.getMessage();
    assertTrue(message.startsWith("does not follow model Desk.reserve (command)\n"), message);
    assertTrue(message.contains("\nmodel Desk.reserve said "), message);
    assertTrue(message.contains("code said "), message);
  }

  /**
   * An outcome that never came up, in a run with no seed set, names the seed it was drawn from, and
   * that seed, given back, draws the same tries and fails the same way: so it can be seen again.
   */
  @Test
  void anOutcomeThatNeverCameUpNamesTheSeedThatDrawsItAgain() {
    GradleWorker.run("test", FollowsTest::theNamedSeedDrawsItAgain);
  }

  private static void theNamedSeedDrawsItAgain() {
    var first = new ArrayList<List<Long>>();
    var failed = assertThrows(AssertionError.class, () -> rejectedNeverComesUp(first));
    var message = String.valueOf(failed.getMessage());
    var named = NAMED_SEED.matcher(message);
    assertTrue(named.find(), message);
    assertTrue(message.contains("\n  rerun: PROPTASTIC_SEED=" + named.group("seed")), message);
    var again = new ArrayList<List<Long>>();
    System.setProperty(Settings.SEED, named.group("seed"));
    try {
      var rerun = assertThrows(AssertionError.class, () -> rejectedNeverComesUp(again));
      assertEquals(message, rerun.getMessage());
    } finally {
      System.clearProperty(Settings.SEED);
    }
    assertEquals(first, again);
  }

  private static final Pattern NAMED_SEED =
      Pattern.compile("never came up in 100 tries \\(seed (?<seed>0x[0-9a-f]+)\\)");

  /**
   * A desk whose limit is far above what's held, so it never rejects: each try kept in {@code
   * tried}.
   */
  private static void rejectedNeverComesUp(List<List<Long>> tried) {
    forAll(
            longs().atLeast(0).atMost(10),
            longs().atLeast(1).atMost(5),
            longs().atLeast(100).atMost(200))
        .follows(
            ReserveModel.started(),
            (held, quantity, limit) -> {
              tried.add(List.of(held, quantity, limit));
              return held + quantity <= limit;
            });
  }

  @Test
  void anOutcomeThatNeverComesUpFails() throws Exception {
    var floor =
        assertThrows(
            AssertionError.class,
            () ->
                forAll(
                        longs().atLeast(0).atMost(10),
                        longs().atLeast(1).atMost(5),
                        longs().atLeast(100).atMost(200))
                    .follows(
                        ReserveModel.started(),
                        (held, quantity, limit) -> held + quantity <= limit));
    assertTrue(
        floor
            .getMessage()
            .startsWith(
                "model Desk.reserve's outcome rejected (it would breach the limit) never came up in"),
        floor.getMessage());
    try (var events = Files.list(dir.resolve("events"))) {
      var event = Files.readString(events.findFirst().orElseThrow());
      assertTrue(event.contains("\"why\":\"outcomes\",\"names\":[\"rejected\"]"), event);
    }
    var said =
        printed(() ->
            forAll(
                    longs().atLeast(0).atMost(10),
                    longs().atLeast(1).atMost(5),
                    longs().atLeast(100).atMost(200))
                .unreachable("rejected", "the limit is far above what's held")
                .follows(
                    ReserveModel.started(), (held, quantity, limit) -> held + quantity <= limit));
    assertTrue(said.contains("rejected unreachable (the limit is far above what's held)"), said);
    var unknown =
        assertThrows(
            IllegalArgumentException.class,
            () ->
                forAll(longs())
                    .unreachable("nope", "why")
                    .follows(ReserveModel.started(), held -> true));
    assertTrue(unknown.getMessage().startsWith("the model Desk.reserve has no outcome \"nope\""));
  }

  @Test
  void aModelAnsweringASetInItsOwnOrderOrABigNumberIsFollowed() {
    var sets =
        printed(() ->
            forAll(sets(integers()).ofSize(atLeast(2), atMost(8)))
                .seed(0x5eed)
                .follows(EchoModel.started(), members -> members));
    assertTrue(sets.startsWith("followed model Echo on 100 tries (command)"), sets);
    var wide =
        printed(() ->
            forAll(longs().map(low -> BigInteger.valueOf(low).shiftLeft(64)))
                .seed(0x5eed)
                .follows(EchoModel.started(), number -> number));
    assertTrue(wide.startsWith("followed model Echo on 100 tries (command)"), wide);
  }
}
