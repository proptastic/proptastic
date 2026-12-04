package io.proptastic;

import static io.proptastic.Proptastic.*;
import static java.time.DayOfWeek.SATURDAY;
import static java.time.DayOfWeek.SUNDAY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.Json;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.math.BigInteger;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** any(T.class) for every primitive, java.time's types and primitive arrays (decision 84). */
class ScalarsByTypeTest {
  record Trade(LocalDate tradeDate, LocalTime at, Instant booked, Duration hold, ZoneOffset zone) {}

  // Records with a byte[] component are what code under test has, and any(…) must draw them; the
  // check's advice, a List<Byte> instead, is for the code's own design, not for its test.
  @SuppressWarnings("ArrayRecordComponent")
  record Packet(byte flags, short port, char code, float ratio, BigInteger id, byte[] body) {}

  record Stamped(LocalDateTime when) {}

  @BeforeEach
  void freshly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.CORPUS, "off");
  }

  @AfterEach
  void asBefore() {
    System.clearProperty(Settings.REPLAY);
    System.clearProperty(Settings.CORPUS);
  }

  private static <T> List<T> drawn(Domain<T> domain, int tries) {
    var drawn = new ArrayList<T>();
    forAll(domain).tries(tries).seed(0x5eedL).check(drawn::add);
    return drawn;
  }

  @Test
  void aRecordOfJavaTimeTypesDrawsFromTheirWords() {
    var trades = drawn(any(Trade.class), 500);
    assertThat(trades)
        .allMatch(
            trade -> trade.tradeDate().getYear() >= 1900 && trade.tradeDate().getYear() <= 2100);
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(any(Trade.class))
                    .check(
                        trade -> {
                          throw new AssertionError("no");
                        }));
    assertThat(failure.getMessage())
        .contains(
            "trade = new Trade(2001-01-01, 00:00, 2001-01-01T00:00:00Z, PT0S, Z)",
            "LocalDate.of(2001, 1, 1),",
            "Instant.parse(\"2001-01-01T00:00:00Z\"),",
            "ZoneOffset.of(\"Z\")))");
  }

  @Test
  void withReachesADateComponent() {
    var weekdays = any(Trade.class).with(Trade::tradeDate, dates().excluding(SATURDAY, SUNDAY));
    assertThat(drawn(weekdays, 2_000))
        .noneMatch(trade -> trade.tradeDate().getDayOfWeek().getValue() > 5);
  }

  @Test
  void everyPrimitiveIsDrawn() {
    var packets = drawn(any(Packet.class), 2_000);
    assertThat(packets).anyMatch(packet -> packet.flags() == Byte.MIN_VALUE);
    assertThat(packets).anyMatch(packet -> packet.port() == Short.MAX_VALUE);
    assertThat(packets).noneMatch(packet -> Character.isSurrogate(packet.code()));
    assertThat(packets).anyMatch(packet -> packet.body().length > 0);
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(any(Packet.class))
                    .check(
                        packet -> {
                          throw new AssertionError("no");
                        }));
    assertThat(failure.getMessage())
        .contains(
            "packet = new Packet(0, 0, 'a', 0.0, 0, HexFormat.of().parseHex(\"\"))",
            "  pin it:\n    .example(\n        new Packet((byte) 0, (short) 0, 'a', 0.0f, new"
                + " BigInteger(\"0\"), HexFormat.of().parseHex(\"\")))");
  }

  @Test
  void aModelsJsonWritesDatesAsIsoTextAndArraysAsArrays() {
    assertThat(Json.plain(new Stamped(LocalDateTime.of(2000, 2, 29, 9, 30))))
        .isEqualTo(java.util.Map.of("when", "2000-02-29T09:30"));
    assertThat(Json.plain(new byte[] {1, -1})).isEqualTo(List.of(1L, -1L));
  }

  sealed interface Shape permits Square, Circle, Arc {}

  record Square(int side) implements Shape {}

  record Circle(int radius) implements Shape {}

  record Arc(int degrees) implements Shape {}

  @Test
  void aSealedTypesSubtypesAreInTheOrderItsPermitsNamesThem() {
    assertThat(PermittedOrder.of(Shape.class))
        .containsExactly(Square.class, Circle.class, Arc.class);
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(any(Shape.class))
                    .check(
                        shape -> {
                          throw new AssertionError("no");
                        }));
    // Square is the first the permits clause names, though Arc is first by name
    assertThat(failure.getMessage()).contains("shape = new Square(0)");
  }

  @Test
  void aPermittedSubtypeThatCantBeLoadedIsNamed() {
    assertThatThrownBy(() -> PermittedOrder.load(Shape.class, "io.proptastic.Gone"))
        .hasMessageContaining("permits io.proptastic.Gone, which can't be loaded");
  }
}
