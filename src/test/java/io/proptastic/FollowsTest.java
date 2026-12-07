package io.proptastic;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.Events;
import io.proptastic.core.GradleWorker;
import io.proptastic.core.Json;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Setting;
import io.proptastic.core.Settings;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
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
  void codeThatFollowsTheModelPassesAndSaysWhatItChecked() {
    var said =
        printed(
            () ->
                forAll(
                        longs().atLeast(0).atMost(100),
                        longs().atLeast(1).atMost(20),
                        longs().atLeast(0).atMost(120))
                    .seed(0x5eed)
                    .follows(
                        ReserveModel.started(),
                        (held, quantity, limit) -> held + quantity <= limit));
    assertTrue(
        said.matches(
            "(?s)followed model Desk.reserve on 100 tries \\(command; proved reserve_keeps_within\\)"
                + " · outcomes approved \\d+ · rejected \\d+\\n  how sure: 0 of 100 tries failed,"
                + " so under 3% of inputs drawn this way fail it \\(95% confidence\\)\\n"),
        said);
  }

  @Test
  void aLeanModelNamedWithoutAPathIsTheProgramLakeBuiltWhereModelsGo() {
    System.setProperty(Setting.MODELS.property(), dir.resolve("models").toString());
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
    }
  }

  @Test
  void aModelsProgramIsItsNameInLowerCaseWithHyphens() {
    assertEquals("trading", Model.executableFor("Trading"));
    assertEquals("trading-desk", Model.executableFor("TradingDesk"));
    assertEquals("desk2-model", Model.executableFor("Desk2Model"));
    assertEquals("trading-model", Model.executableFor("trading-model"));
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
  void anOutcomeThatNeverComesUpFails() {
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
    var said =
        printed(
            () ->
                forAll(
                        longs().atLeast(0).atMost(10),
                        longs().atLeast(1).atMost(5),
                        longs().atLeast(100).atMost(200))
                    .unreachable("rejected", "the limit is far above what's held")
                    .follows(
                        ReserveModel.started(),
                        (held, quantity, limit) -> held + quantity <= limit));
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
  void valuesAreComparedAsJson() {
    assertEquals(Map.of("a", 1L, "b", List.of(2L, "x")), Json.read("{\"a\":1,\"b\":[2,\"x\"]}"));
    record Pair(int left, String right) {}
    assertEquals(Map.of("left", 1L, "right", "x"), Json.plain(new Pair(1, "x")));
    assertEquals(2.5, Json.read("2.5"));
    assertThrows(IllegalArgumentException.class, () -> Json.read("{"));
  }

  /** A sum type, as a sealed interface of records. */
  sealed interface Move permits Deposit, Withdraw, Close {}

  record Deposit(long amount) implements Move {}

  record Withdraw(long amount) implements Move {}

  record Close() implements Move {}

  enum Side {
    BUY
  }

  /** What decision 33 pins of a model's JSON, so two editions that follow one model agree. */
  @Test
  void theContractPinsTheModelsJson() {
    // an optional value is its value, or null
    assertEquals(5L, Json.plain(Optional.of(5)));
    assertEquals(null, Json.plain(Optional.empty()));
    // a map's keys are strings: numbers in decimal, enums by name
    var keyed = new TreeMap<Object, Object>(Map.of(1, "a"));
    assertEquals(Map.of("1", "a"), Json.plain(keyed));
    assertEquals(Map.of("BUY", 1L), Json.plain(Map.of(Side.BUY, 1)));
    // whole numbers are one type, past a double's 2^53
    assertEquals(9_007_199_254_740_993L, Json.read("9007199254740993"));
    assertEquals(Long.MIN_VALUE, Json.plain(Long.MIN_VALUE));
    assertEquals(5L, Json.plain(BigInteger.valueOf(5)));
    assertEquals(Long.MAX_VALUE, Json.read("9223372036854775807"));
  }

  @Test
  void aSumTypesValueIsTaggedWithItsVariant() {
    assertEquals(Map.of("Deposit", Map.of("amount", 5L)), Json.plain(new Deposit(5)));
    assertEquals("{\"Withdraw\":{\"amount\":5}}", Events.json(Json.plain(new Withdraw(5))));
    assertFalse(Json.same(Json.read("{\"Deposit\":{\"amount\":5}}"), Json.plain(new Withdraw(5))));
    // a variant without components is its name, as an enum's constant
    assertEquals("Close", Json.plain(new Close()));
    assertEquals(
        List.of("Close", Map.of("Deposit", Map.of("amount", 1L))),
        Json.plain(List.of(new Close(), new Deposit(1))));
    // a record of no sum type is its components alone, and so is a variant in a TLA+ state
    record Pair(int left, String right) {}
    assertEquals(Map.of("left", 1L, "right", "x"), Json.plain(new Pair(1, "x")));
    assertEquals(Map.of("amount", 5L), Json.untagged(new Deposit(5)));
  }

  @Test
  void aSetIsComparedAsASet() {
    var set = Json.plain(new LinkedHashSet<>(List.of(1, 2, 3)));
    assertTrue(Json.same(Json.read("[3,1,2]"), set));
    assertTrue(Json.same(Json.read("[3,1,2,1]"), set));
    assertFalse(Json.same(Json.read("[3,1]"), set));
    assertFalse(Json.same(Json.read("[3,1,2,4]"), set));
    // inside a record, and a list still in order
    record Book(Set<String> tags, List<Integer> pages) {}
    var book = Json.plain(new Book(Set.of("a", "b"), List.of(1, 2)));
    assertTrue(Json.same(Json.read("{\"tags\":[\"b\",\"a\"],\"pages\":[1,2]}"), book));
    assertFalse(Json.same(Json.read("{\"tags\":[\"b\",\"a\"],\"pages\":[2,1]}"), book));
    // a set of sets
    var nested = Json.plain(Set.of(Set.of(1, 2), Set.of(3)));
    assertTrue(Json.same(Json.read("[[3],[2,1]]"), nested));
  }

  @Test
  void aWholeNumberPast64BitsIsExact() {
    var past = new BigInteger("-18446744073709551617");
    assertEquals(past, Json.read("-18446744073709551617"));
    assertEquals(past, Json.plain(past));
    assertEquals("-18446744073709551617", Events.json(Json.plain(past)));
    assertTrue(Json.same(Json.read("-18446744073709551617"), Json.plain(past)));
    assertFalse(Json.same(Json.read("-1.8446744073709552E19"), Json.plain(past)));
  }

  @Test
  void aModelAnsweringASetInItsOwnOrderOrABigNumberIsFollowed() {
    var sets =
        printed(
            () ->
                forAll(sets(integers()).ofSize(atLeast(2), atMost(8)))
                    .seed(0x5eed)
                    .follows(EchoModel.started(), members -> members));
    assertTrue(sets.startsWith("followed model Echo on 100 tries (command)"), sets);
    var wide =
        printed(
            () ->
                forAll(longs().map(low -> BigInteger.valueOf(low).shiftLeft(64)))
                    .seed(0x5eed)
                    .follows(EchoModel.started(), number -> number));
    assertTrue(wide.startsWith("followed model Echo on 100 tries (command)"), wide);
  }
}
