package formats;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.Base64;
import java.util.Locale;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/guides/formats.mdx: base64 by construction, hostile paths, and formats as recipes. */
class FormatsTest {
  // snippet: base64-round-trip
  @Test
  void aBase64TextDecodesAndEncodesBack() {
    forAll(bytes().inBase64())
        .check(
            text -> {
              var bytes = Base64.getDecoder().decode(text);
              assertEquals(text, Base64.getEncoder().encodeToString(bytes));
            });
  }

  // end snippet

  @Tag("failing")
  // snippet: base64-non-canonical
  @Test
  void onlyOneTextDecodesToTheseBytes() {
    forAll(bytes().nonEmpty().inBase64().nonCanonical())
        .check(
            text -> {
              byte[] bytes;
              try {
                bytes = Base64.getDecoder().decode(text);
              } catch (IllegalArgumentException refused) {
                return; // refusing it is right
              }
              assertEquals(text, Base64.getEncoder().encodeToString(bytes));
            });
  }

  // end snippet

  @Tag("failing")
  // snippet: paths-dot-git
  @Test
  void aCheckoutNeverWritesIntoDotGit() {
    forAll(paths())
        .check(
            path -> {
              if (Checkout.accepts(path)) {
                for (var name : path.split("/", -1)) {
                  assertNotEquals(".git", name.toLowerCase(Locale.ROOT));
                }
              }
            });
  }

  // end snippet

  // snippet: hex-colour
  static final String HEX = "[0-9a-fA-F]";
  static final String COLOUR = "#(%1$s{3,4}|%1$s{6}|%1$s{8})".formatted(HEX);

  @Test
  void aColourParsesToItsRgb() {
    forAll(strings().matching(COLOUR).edges("#000000", "#FFFFFF", "#fff"))
        .check(
            colour -> {
              boolean shortForm = colour.length() <= 5;
              assertEquals(shortForm, Colours.isShort(colour));
            });
  }

  // end snippet

  @Tag("failing")
  // snippet: locales
  @Test
  void aTitleLowersTheSameEverywhere() {
    var locales =
        elements(
            Locale.ROOT,
            Locale.forLanguageTag("tr"),
            Locale.forLanguageTag("az"),
            Locale.forLanguageTag("lt"));
    forAll(locales)
        .check(
            locale -> {
              var lowered = "TITLE".toLowerCase(locale);
              assertEquals("title", lowered);
            });
  }

  // end snippet

  @Tag("failing")
  // snippet: numerals-quantity
  @Test
  void aQuantityReadsAsItWasTyped() {
    forAll(numerals())
        .check(
            text -> {
              var quantity = Quantities.parse(text);
              quantity.ifPresent(typed -> assertEquals(text, typed.toString()));
            });
  }

  // end snippet
}
