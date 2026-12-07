package io.proptastic;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.Events;
import io.proptastic.core.Json;
import io.proptastic.core.Settings;
import java.math.BigInteger;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A property that follows a model: the model's answer, the floor, and what a pass says.
 *
 * <p>The tests that start no model's process; FollowsTest, in the integration tier, has those that
 * do.
 */
class FollowedValuesTest {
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
  void aModelsProgramIsItsNameInLowerCaseWithHyphens() {
    assertEquals("trading", Model.executableFor("Trading"));
    assertEquals("trading-desk", Model.executableFor("TradingDesk"));
    assertEquals("desk2-model", Model.executableFor("Desk2Model"));
    assertEquals("trading-model", Model.executableFor("trading-model"));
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
}
