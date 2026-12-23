package io.proptastic;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.atLeast;
import static io.proptastic.bounds.Bounds.atMost;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.Choices;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import io.proptastic.core.TypedChoices;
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
  void nonCanonicalBase64IsWrongInEachWay() {
    for (var base64 :
        List.of(bytes().inBase64(), bytes().inBase64(Base64.getUrlEncoder().withoutPadding()))) {
      var digits = new ArrayList<Integer>();
      for (var text : drawn(base64.nonCanonical())) {
        int padding = text.length() - text.replace("=", "").length();
        if ((text.length() - padding) % 4 == 1) {
          digits.add(padding);
        }
      }
      // a group cut off after its first character: alone, before one =, or padded to a group
      assertThat(digits).contains(0, 1, 3).allMatch(padding -> padding != 2);
    }
  }

  private static String replayed(Domain<String> domain, long... choices) {
    return new Source(Choices.replay(TypedChoices.untyped(choices))).draw(domain);
  }

  /** An edge or not, each byte after a flag, a last flag, the way it's wrong, a cut's padding. */
  @Test
  void eachWayBase64IsWrongHasItsChoice() {
    var base64 = bytes().inBase64().nonCanonical();
    assertEquals("AI==", replayed(base64, 0, 1, 0, 0, 0));
    assertEquals("AAC=", replayed(base64, 0, 1, 0, 1, 0, 0, 0));
    assertEquals("AA=", replayed(base64, 0, 1, 0, 0, 1));
    assertEquals("AAA", replayed(base64, 0, 1, 0, 1, 0, 0, 1));
    assertEquals("AAAA=", replayed(base64, 0, 1, 0, 1, 0, 1, 0, 0));
    assertEquals("=", replayed(base64));
    for (var cut :
        List.of(base64, bytes().inBase64(Base64.getEncoder().withoutPadding()).nonCanonical())) {
      assertEquals("A", replayed(cut, 0, 1, 0, 0, 2, 0));
      assertEquals("A=", replayed(cut, 0, 1, 0, 0, 2, 1));
      assertEquals("A===", replayed(cut, 0, 1, 0, 0, 2, 2));
      assertEquals("/", replayed(cut, 0, 1, 255, 1, 0, 0, 2, 0));
      assertEquals("A", replayed(cut, 0, 0, 1, 0));
      assertEquals("AAAAA=", replayed(cut, 0, 1, 0, 1, 0, 1, 0, 0, 1, 1));
    }
  }

  @Test
  void aDecoderThatDropsACharacterLeftOverFails() {
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(bytes().inBase64().nonCanonical())
                    .check(text -> assertThat(text.replace("=", "").length() % 4).isNotEqualTo(1)));
    assertThat(failure.getMessage()).contains(".example(\"A\")");
  }

  @Test
  void javasDecoderTakesNonZeroPadBits() {
    // what makes .nonCanonical() worth drawing: the same bytes from two texts
    assertArrayEquals(Base64.getDecoder().decode("AA=="), Base64.getDecoder().decode("AB=="));
  }

  /** The bytes {@code domain} draws from {@code choices}, the rest of them 0. */
  private static byte[] replayedBytes(Domain<byte[]> domain, long... choices) {
    return new Source(Choices.replay(TypedChoices.untyped(choices))).draw(domain);
  }

  /** An edge's flag, which edge, then for the drawn sizes a flag for each byte past the least. */
  @Test
  void theFirstEdgeIsTheLeastSizesZeroBytesAndTheDrawnOnesGrowOnlyByAFlag() {
    var pairs = bytes().ofSize(atLeast(2), atMost(16));
    assertThat(replayedBytes(pairs, 1, 0)).containsExactly(0, 0);
    assertThat(replayedBytes(pairs, 1, 1, 0)).containsExactly(0, 0);
    assertThat(replayedBytes(pairs, 1, 2, 1, 0)).containsExactly(0xFF, 0xFF, 0xFF);
  }
}
