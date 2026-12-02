package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.Json;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Setting;
import io.proptastic.core.Settings;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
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
  sealed interface Move permits Deposit, Withdraw {}

  record Deposit(long amount) implements Move {}

  record Withdraw(long amount) implements Move {}

  enum Side {
    BUY
  }

  /** What decision 33 pins of a model's JSON, so two editions that follow one model agree. */
  @Test
  void theContractPinsTheModelsJson() {
    // a sum type's value is its variant's object, untagged
    assertEquals(Map.of("amount", 5L), Json.plain(new Deposit(5)));
    assertEquals(Json.plain(new Deposit(5)), Json.plain(new Withdraw(5)));
    // an optional value is its value, or null
    assertEquals(5L, Json.plain(Optional.of(5)));
    assertEquals(null, Json.plain(Optional.empty()));
    // a map's keys are strings: numbers in decimal, enums by name
    var keyed = new TreeMap<Object, Object>(Map.of(1, "a"));
    assertEquals(Map.of("1", "a"), Json.plain(keyed));
    assertEquals(Map.of("BUY", 1L), Json.plain(Map.of(Side.BUY, 1)));
    // whole numbers are exact to 64 bits, past a double's 2^53
    assertEquals(9_007_199_254_740_993L, Json.read("9007199254740993"));
    assertEquals(Long.MIN_VALUE, Json.plain(Long.MIN_VALUE));
    assertThrows(NumberFormatException.class, () -> Json.read("9223372036854775808"));
  }
}
