package io.proptastic;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.atMost;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** bytes(), .inBase64(), .inHex() and .nonCanonical() (decision 88). */
class BytesTest {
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

  private static <T> List<T> drawn(Domain<T> domain) {
    var drawn = new ArrayList<T>();
    forAll(domain).tries(2_000).seed(0x5eedL).check(drawn::add);
    return drawn;
  }

  @Test
  void bytesHaveTheirEdgesAndSizes() {
    var drawn = drawn(bytes().ofSize(atMost(16)));
    assertThat(drawn).allMatch(each -> each.length <= 16);
    assertThat(drawn).anyMatch(each -> each.length == 0);
    assertThat(drawn).anyMatch(each -> each.length > 2 && allAre(each, (byte) 0xFF));
    assertThat(drawn).anyMatch(each -> each.length > 2 && allAre(each, (byte) 0));
  }

  private static boolean allAre(byte[] bytes, byte value) {
    for (var each : bytes) {
      if (each != value) {
        return false;
      }
    }
    return true;
  }

  @Test
  void aFailureShrinksToTheFewestZeroBytes() {
    var failure =
        assertThrows(
            PropertyFailure.class,
            () -> forAll(bytes()).check(data -> assertThat(data.length).isLessThan(3)));
    assertThat(failure.getMessage())
        .contains(
            "data = HexFormat.of().parseHex(\"000000\")",
            ".example(HexFormat.of().parseHex(\"000000\"))");
  }

  @Test
  void base64AndHexAreTheBytesCanonicalEncoding() {
    for (var text : drawn(bytes().inBase64())) {
      assertEquals(text, Base64.getEncoder().encodeToString(Base64.getDecoder().decode(text)));
    }
    var url = Base64.getUrlEncoder().withoutPadding();
    for (var text : drawn(bytes().inBase64(url))) {
      assertEquals(text, url.encodeToString(Base64.getUrlDecoder().decode(text)));
    }
    var hex = drawn(bytes().inHex());
    assertThat(hex).anyMatch(text -> text.matches(".*[A-F].*"));
    for (var text : hex) {
      var lower = HexFormat.of().formatHex(HexFormat.of().parseHex(text));
      assertThat(text).isIn(lower, lower.toUpperCase(java.util.Locale.ROOT));
    }
  }

  @Test
  void nonCanonicalTextIsNeverTheCanonicalEncoding() {
    var decoder = Base64.getDecoder();
    for (var text : drawn(bytes().inBase64().nonCanonical())) {
      byte[] decoded;
      try {
        decoded = decoder.decode(text);
      } catch (IllegalArgumentException refused) {
        continue;
      }
      assertThat(Base64.getEncoder().encodeToString(decoded)).isNotEqualTo(text);
    }
    for (var text : drawn(bytes().inHex().nonCanonical())) {
      assertThat(text.length() % 2).isOne();
    }
  }

  @Test
  void javasDecoderTakesNonZeroPadBits() {
    // what makes .nonCanonical() worth drawing: the same bytes from two texts
    assertArrayEquals(Base64.getDecoder().decode("AA=="), Base64.getDecoder().decode("AB=="));
  }
}
