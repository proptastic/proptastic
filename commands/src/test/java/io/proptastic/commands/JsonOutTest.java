package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** JSON written as the CLI writes it: keys in order, its escapes, its numbers, its layout. */
class JsonOutTest {
  @Test
  void anObjectKeepsItsKeysInTheOrderTheyWerePut() {
    assertThat(
            JsonOut.write(JsonOut.object("b", 1, "a", List.of(true, "x"), "c", Optional.empty())))
        .isEqualTo("{\"b\":1,\"a\":[true,\"x\"],\"c\":null}");
  }

  @Test
  void aStringEscapesOnlyWhatJsonMust() {
    assertThat(JsonOut.write("a\"b\\c\n\r\t\b\f\u0001\u001f é  "))
        .isEqualTo("\"a\\\"b\\\\c\\n\\r\\t\\b\\f\\u0001\\u001f é  \"");
  }

  @Test
  void aDecimalIsWrittenInItsShortestDigits() {
    assertThat(JsonOut.decimal(7.0)).isEqualTo("7.0");
    assertThat(JsonOut.decimal(0.015169)).isEqualTo("0.015169");
    assertThat(JsonOut.decimal(28.0)).isEqualTo("28.0");
    assertThat(JsonOut.decimal(-3.5)).isEqualTo("-3.5");
    assertThat(JsonOut.decimal(12345678.0)).isEqualTo("12345678.0");
    assertThat(JsonOut.decimal(0.0001)).isEqualTo("0.0001");
    assertThat(JsonOut.decimal(1e-7)).isEqualTo("1e-7");
    assertThat(JsonOut.decimal(1.5e16)).isEqualTo("1.5e16");
    assertThat(JsonOut.decimal(1e15)).isEqualTo("1000000000000000.0");
    assertThat(JsonOut.decimal(0.0)).isEqualTo("0.0");
    assertThat(JsonOut.decimal(Double.NaN)).isEqualTo("null");
  }

  @Test
  void prettyLaysOutAKeyOrAnItemALine() {
    assertThat(
            JsonOut.pretty(
                JsonOut.object("a", 1, "b", List.of(), "c", JsonOut.object(), "d", List.of(1, 2))))
        .isEqualTo("{\n  \"a\": 1,\n  \"b\": [],\n  \"c\": {},\n  \"d\": [\n    1,\n    2\n  ]\n}");
  }
}
