package io.proptastic.core;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

/** A replay token as text (decision 226), and which tries it fits. */
class TokenTest {
  private static final String PROPERTY = "com.example.SortTest#sortKeepsSize()";

  private static Token token(String choices) {
    return Token.of(PROPERTY, TypedChoices.parse(choices), null).orElseThrow();
  }

  @Test
  void itsCheckIsANewIdsAndItsChoicesHaveNoBounds() {
    var choices = "1/1 124/255 0/1 0/9 0/9 0/1 7/7";
    var check = Store.hash(PROPERTY, choices).substring(1);
    assertEquals("pt1_" + check + "_1_124_z4_7", token(choices).text());
    assertEquals("pt1_" + check + "_…", token(choices).shown());
  }

  @Test
  void oneZeroIsWrittenAsItIsAndNoChoicesAsNothing() {
    assertTrue(token("0/1 1/1 0/1").text().endsWith("_0_1_0"));
    assertTrue(token("").text().matches("pt1_[0-9a-f]{8}"));
    assertEquals(token("").text(), token("").shown());
  }

  @Test
  void everySequenceComesBackFromItsToken() {
    forAll(lists(oneOf(elements(0L), longs())))
        .check(values -> {
          var typed = TypedChoices.untyped(values.stream().mapToLong(Long::longValue).toArray());
          var text = Token.of(PROPERTY, typed, null).orElseThrow().text();
          assertTrue(text.matches("[a-z0-9_]+"), text);
          var read = Token.parse(text).orElseThrow();
          assertArrayEquals(typed.values(), read.choices().values());
          assertEquals(values.size(), read.size());
          assertTrue(read.fits(PROPERTY, typed));
          assertEquals(text, read.text());
        });
  }

  @Test
  void aZonesTokenEndsInItsTzdb() {
    var made = Token.of(PROPERTY, TypedChoices.parse("3/9"), "2026e").orElseThrow();
    assertTrue(made.text().endsWith("_3_tz2026e"), made.text());
    var read = Token.parse(made.text()).orElseThrow();
    assertEquals("2026e", read.tzdb());
    assertEquals(1, read.size());
    assertNull(Token.parse(token("3/9").text()).orElseThrow().tzdb());
  }

  @Test
  void aTzdbATokenCantHoldIsLeftOut() {
    for (var version : List.of("2026-E", "", "2026e2026e2026e2026e1")) {
      assertEquals(
          token("3/9").text(),
          Token.of(PROPERTY, TypedChoices.parse("3/9"), version).orElseThrow().text());
    }
  }

  @Test
  void onlyWhatAWriterWritesIsRead() {
    for (var refused :
        List.of(
            "",
            "pt1",
            "pt1_",
            "pt1_50f2b39",
            "pt1_50f2b3933",
            "pt1_50F2B393",
            "pt1_50f2b393_",
            "pt1_50f2b393_1_",
            "pt1_50f2b393__1",
            "pt1_50f2b393_01",
            "pt1_50f2b393_z",
            "pt1_50f2b393_z0",
            "pt1_50f2b393_z1",
            "pt1_50f2b393_z02",
            "pt1_50f2b393_0_0",
            "pt1_50f2b393_z2_0",
            "pt1_50f2b393_z2_z2",
            "pt1_50f2b393_z1000001",
            "pt1_50f2b393_z1000000_0",
            "pt1_50f2b393_z1000000_1",
            "pt1_50f2b393_z999999_1_1",
            "pt1_50f2b393_z99999999999",
            "pt1_50f2b393_18446744073709551616",
            "pt1_50f2b393_-1",
            "pt1_50f2b393_1/1",
            "pt1_50f2b393_1 ",
            "pt1_50f2b393_1_tz",
            "pt1_50f2b393_1_tz2026e_1",
            "pt2_50f2b393_1",
            "c50f2b393")) {
      assertEquals(Optional.empty(), Token.parse(refused), refused);
    }
    assertEquals(1_000_000, Token.parse("pt1_50f2b393_z1000000").orElseThrow().size());
    assertEquals(1_000_000, Token.parse("pt1_50f2b393_1_z999999").orElseThrow().size());
    assertEquals(
        -1, Token.parse("pt1_50f2b393_18446744073709551615").orElseThrow().choices().value(0));
  }

  @Test
  void moreChoicesThanATokenHoldsHaveNone() {
    assertTrue(Token.of(PROPERTY, TypedChoices.untyped(new long[1_000_000]), null).isPresent());
    assertTrue(Token.of(PROPERTY, TypedChoices.untyped(new long[1_000_001]), null).isEmpty());
  }

  @Test
  void itFitsATryThatStartsWithItsChoicesUnderTheirBounds() {
    var token = token("1/1 124/255");
    assertTrue(token.fits(PROPERTY, TypedChoices.parse("1/1 124/255")));
    assertTrue(token.fits(PROPERTY, TypedChoices.parse("1/1 124/255 0/1")));
    assertFalse(token.fits("another", TypedChoices.parse("1/1 124/255")));
    assertFalse(token.fits(PROPERTY, TypedChoices.parse("1/1 124/254")));
    assertFalse(token.fits(PROPERTY, TypedChoices.parse("1/1 123/255")));
    assertFalse(token.fits(PROPERTY, TypedChoices.parse("1/1")));
    assertFalse(token("1/1 0/0").fits(PROPERTY, TypedChoices.parse("1/1")));
    assertTrue(token.startsAs(TypedChoices.parse("1/1")));
    assertTrue(token.startsAs(TypedChoices.parse("1/1 124/255 3/3")));
    assertFalse(token.startsAs(TypedChoices.parse("0/1")));
  }

  @Test
  void theReplaySettingTakesOneOrFalse() {
    assertEquals(Optional.empty(), settings(Map.of()).token());
    assertTrue(settings(Map.of()).replay());
    assertFalse(settings(Map.of("PROPTASTIC_REPLAY", "false")).replay());
    assertEquals(Optional.empty(), settings(Map.of("PROPTASTIC_REPLAY", "true")).token());
    var given = settings(Map.of("PROPTASTIC_REPLAY", "pt1_50f2b393_1_z2"));
    assertTrue(given.replay());
    assertEquals("pt1_50f2b393_1_z2", given.token().orElseThrow().toString());
    for (var cut : List.of("pt1_50f2b39", "pt2_50f2b393_1")) {
      assertEquals(
          "proptastic: PROPTASTIC_REPLAY is "
              + cut
              + ", which isn't a whole replay token: copy all of it from the failure's replay"
              + " line, pt1_ and what follows",
          assertThrows(
                  IllegalArgumentException.class, () -> settings(Map.of("PROPTASTIC_REPLAY", cut)))
              .getMessage());
    }
  }

  private static Settings settings(Map<String, String> environment) {
    return Settings.from(100, OptionalLong.empty(), Optional.empty(), environment);
  }

  @Test
  void aFactStacksThemAllOnceItsLinePassesTheWidth() {
    // two spaces, the key, a colon and a space, then the value: 100 in all
    var fits = List.of(new Report.Fact("pin it", "x".repeat(90)));
    assertFalse(Report.stacks(fits, 100));
    assertEquals("a\n  pin it: " + "x".repeat(90), Report.block("a", fits, List.of(), 100));
    var past = List.of(new Report.Fact("pin it", "x".repeat(91)));
    assertTrue(Report.stacks(past, 100));
    assertFalse(Report.stacks(List.of(new Report.Fact("replay", "x".repeat(91))), 100));
  }

  @Test
  void theReplayLineTakesItAsEachCommandDoes() {
    assertEquals("PROPTASTIC_REPLAY=pt1_x", Host.replay(Optional.empty(), "pt1_x"));
    assertEquals(
        "PROPTASTIC_REPLAY=pt1_x ./gradlew test --tests 'A.b'",
        Host.replay(Optional.of("./gradlew test --tests 'A.b'"), "pt1_x"));
    assertEquals(
        "proptastic run --only='A#b()' --replay=pt1_x",
        Host.replay(Optional.of("proptastic run --only='A#b()'"), "pt1_x"));
    assertEquals(
        "./mvnw proptastic:run -Dproptastic.only='A#b()' -Dproptastic.replay=pt1_x",
        Host.replay(Optional.of("./mvnw proptastic:run -Dproptastic.only='A#b()'"), "pt1_x"));
  }
}
