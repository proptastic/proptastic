package io.proptastic.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StoreAndShowTest {
  @TempDir Path dir;

  @Test
  void aCounterexampleLoadsBackThenGoes() {
    var store = new Store(dir);
    store.save(
        "a.B#c(java.util.List)",
        42,
        TypedChoices.parse("1/1 18446744073709551615/18446744073709551615 0/9"));
    var saved = store.load("a.B#c(java.util.List)").orElseThrow();
    assertEquals(42, saved.seed());
    assertArrayEquals(new long[] {1, -1L, 0}, saved.choices().values());
    assertArrayEquals(new long[] {1, -1L, 9}, saved.choices().bounds());
    store.delete("a.B#c(java.util.List)");
    assertTrue(store.load("a.B#c(java.util.List)").isEmpty());
  }

  /**
   * The file's id is trusted, never hashed again (decision 67): saving the same choices keeps it,
   * whatever form they were in; other choices get an id of their own. A file from before ids gets
   * the hash of its choices line as written; one in a form this reader doesn't know isn't read.
   */
  @Test
  void aSavedIdIsKeptNotRecomputed() throws Exception {
    var store = new Store(dir);
    var property = "a.B#c()";
    Files.createDirectories(store.file(property).getParent());
    Files.writeString(store.file(property), "id=c0000000a\nseed=1\nchoices=7 0\n");
    assertEquals("c0000000a", store.load(property).orElseThrow().id());
    assertEquals("c0000000a", store.save(property, 2, TypedChoices.parse("7/9 0/1")).id());
    assertEquals("id=c0000000a\nseed=2\nchoices=7/9 0/1\n", Files.readString(store.file(property)));
    var other = store.save(property, 2, TypedChoices.parse("6/9 0/1")).id();
    assertEquals(Store.hash(property, "6/9 0/1"), other);

    Files.writeString(store.file(property), "seed=1\nchoices=7 0\n");
    assertEquals(Store.hash(property, "7 0"), store.load(property).orElseThrow().id());
    Files.writeString(store.file(property), "format=2\nid=c0000000a\nseed=1\nchoices=7/9\n");
    assertTrue(store.load(property).isEmpty());
    Files.writeString(store.file(property), "id=C0000000A\nseed=1\nchoices=7/9\n");
    assertTrue(store.load(property).isEmpty());
    Files.writeString(store.file(property), "id=c0000000a\nseed=1\nchoices=7/9  0/1\n");
    assertTrue(store.load(property).isEmpty());
  }

  record Trade(String symbol, long quantity, Side side) {}

  enum Side {
    BUY,
    SELL
  }

  /** With several draws, each pinned value is named in a comment; one, or none named, isn't. */
  @Test
  void aPinNamesEachOfSeveralValues() {
    var here = Show.in(StoreAndShowTest.class);
    Object[] two = {1, 0L};
    assertEquals(
        Optional.of(".example(/* low */ 1, /* high */ 0L)"),
        here.example(two, List.of("low", "high"), 100));
    assertEquals(Optional.of(".example(1, 0L)"), here.example(two, List.of(), 100));
    // a draw with no name has no comment; the others keep theirs (decision 141)
    assertEquals(
        Optional.of(".example(1, /* high */ 0L)"),
        here.example(two, java.util.Arrays.asList(null, "high"), 100));
    Object[] one = {List.of(0, 0)};
    assertEquals(Optional.of(".example(List.of(0, 0))"), here.example(one, List.of("xs"), 100));
    // broken over lines, each value keeps its name on its own line
    assertEquals(
        Optional.of(".example(\n    /* xs */ List.of(0, 0),\n    /* n */ 1)"),
        here.example(new Object[] {List.of(0, 0), 1}, List.of("xs", "n"), 30));
  }

  @Test
  void valuesReadAsJava() {
    assertEquals("[0, 0]", Show.of(List.of(0, 0)));
    assertEquals("\"a\\\"b\\n\"", Show.of("a\"b\n"));
    // named as this test names them, and from their top-level class anywhere else
    var here = Show.in(StoreAndShowTest.class);
    assertEquals("new Trade(\"|\", 0, Side.BUY)", here.value(new Trade("|", 0, Side.BUY)));
    assertEquals(
        "new StoreAndShowTest.Trade(\"|\", 0, StoreAndShowTest.Side.BUY)",
        Show.of(new Trade("|", 0, Side.BUY)));
    // numbers as people write them, a bound by its name; the source form keeps Java's literals
    assertEquals(
        "[Integer.MIN_VALUE, 0, NaN]", Show.of(List.of(Integer.MIN_VALUE, 0L, Double.NaN)));
    // and as they are, for an event (decision 188)
    assertEquals(
        "[-2147483648, 0, NaN]",
        Show.anywhere().raw().value(List.of(Integer.MIN_VALUE, 0L, Double.NaN)));
    assertEquals(
        Optional.of("List.of(Integer.MIN_VALUE, 0L, Double.NaN)"),
        Show.source(List.of(Integer.MIN_VALUE, 0L, Double.NaN)));
    assertEquals("\"\\udbff\\udfff\"", Show.of(new String(Character.toChars(0x10FFFF))));
    // invisible characters print as escapes, so a drawn string can't reorder what's read
    assertEquals("\"a\\u202eb\\u2028\"", Show.of("a\u202eb\u2028"));
  }

  @Test
  void sourceFormsPasteIntoAnExample() {
    assertEquals(Optional.of("List.of(0, 0)"), Show.source(List.of(0, 0)));
    assertEquals(Optional.of("List.of()"), Show.source(List.of()));
    assertEquals(
        Optional.of("List.of(new Trade(\"a\\\\b\", 5L, Side.SELL))"),
        Show.in(StoreAndShowTest.class).code(List.of(new Trade("a\\b", 5, Side.SELL))));
    assertEquals(Optional.of("Set.of(1)"), Show.source(Set.of(1)));
    assertEquals(Optional.of("Map.of(\"a\", 1)"), Show.source(Map.of("a", 1)));
    assertEquals(
        Optional.of("Optional.of(Optional.empty())"), Show.source(Optional.of(Optional.empty())));
    assertEquals(Optional.of("Double.NaN"), Show.source(Double.NaN));
    assertEquals(Optional.of("-0.5"), Show.source(-0.5));
    // an object proptastic can't spell has no source form, nor does a list holding one
    assertEquals(Optional.empty(), Show.source(List.of(new Object())));
  }

  /** A trade whose symbol may be missing. */
  record Unnamed(@Nullable String symbol, long quantity) {}

  @Test
  void aNullPrintsAsNull() {
    var here = Show.in(StoreAndShowTest.class);
    assertEquals("new Unnamed(null, 1)", here.value(new Unnamed(null, 1)));
    assertEquals(Optional.of("new Unnamed(null, 1L)"), here.code(new Unnamed(null, 1)));
    assertEquals("[1, null]", Show.of(Arrays.asList(1, null)));
    assertEquals(Optional.empty(), Show.source(Arrays.asList(1, null)));
    assertEquals("{\"a\"=null}", Show.of(Collections.singletonMap("a", null)));
    // List.of and Map.of throw on a null, so a collection holding one has no source form
    assertEquals(Optional.empty(), Show.source(Collections.singletonMap("a", null)));
    assertEquals(
        Optional.of(".example(new Unnamed(null, 1L))"),
        here.example(new Object[] {new Unnamed(null, 1)}, 100));
    assertEquals(
        Optional.of("Unnamed(symbol, quantity)"),
        here.recordShapes(new Object[] {new Unnamed(null, 1)}));
  }

  @Test
  void seedsReadAsTheyPrint() {
    assertEquals(0x5eed, Settings.parseSeed(Settings.hex(0x5eed)));
    assertEquals(-1L, Settings.parseSeed(Settings.hex(-1L)));
    assertEquals(0x42, Settings.parseSeed(" 0x42 "));
    // a bare number is refused, never guessed at as decimal or hex
    org.junit.jupiter.api.Assertions.assertThrows(
        NumberFormatException.class, () -> Settings.parseSeed("12345"));
    org.junit.jupiter.api.Assertions.assertThrows(
        NumberFormatException.class, () -> Settings.parseSeed("5eed"));
    assertEquals("0x5eed", Settings.literal(0x5eed));
    assertEquals("0xffffffffffffffffL", Settings.literal(-1L));
  }
}
