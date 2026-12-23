package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The identifiers module: each value passes its check, and a mistyped one fails it (decision 98).
 */
class IdentifiersTest {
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

  private static List<String> drawn(Domain<String> domain) {
    var drawn = new ArrayList<String>();
    forAll(domain).tries(1_000).seed(0x5eedL).check(drawn::add);
    return drawn;
  }

  private static String smallest(Domain<String> domain) {
    return smallest(domain, 0x5eedL);
  }

  private static String smallest(Domain<String> domain, long seed) {
    return assertThrows(
            PropertyFailure.class,
            () ->
                forAll(domain)
                    .seed(seed)
                    .check(value -> {
                      throw new AssertionError(value);
                    }))
        .input();
  }

  /** The Luhn check, written apart from the module's: the sum's last digit is 0. */
  private static boolean luhnPasses(String digits) {
    int sum = 0;
    for (int i = 0; i < digits.length(); i++) {
      int digit = digits.charAt(digits.length() - 1 - i) - '0';
      if (i % 2 == 1) {
        digit = digit * 2 > 9 ? digit * 2 - 9 : digit * 2;
      }
      sum += digit;
    }
    return sum % 10 == 0;
  }

  /** ISO 13616's check, written apart: the rearranged IBAN, letters as numbers, mod 97 is 1. */
  private static boolean ibanPasses(String iban) {
    var moved = iban.substring(4) + iban.substring(0, 4);
    var digits = new StringBuilder();
    moved.chars().forEach(each -> digits.append(Character.digit(each, 36)));
    return new BigInteger(digits.toString()).mod(BigInteger.valueOf(97)).intValue() == 1;
  }

  private static boolean isinPasses(String isin) {
    var digits = new StringBuilder();
    isin.chars().forEach(each -> digits.append(Character.digit(each, 36)));
    return luhnPasses(digits.toString());
  }

  private static boolean isbnPasses(String isbn) {
    int sum = 0;
    for (int i = 0; i < 13; i++) {
      sum += (isbn.charAt(i) - '0') * (i % 2 == 0 ? 1 : 3);
    }
    return sum % 10 == 0;
  }

  /**
   * Whether one character of {@code typed}, put right, makes it pass {@code identifier}'s check.
   */
  private static boolean oneOff(Identifier identifier, String typed) {
    var alphabet = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    for (int at = 0; at < typed.length(); at++) {
      for (int c = 0; c < alphabet.length(); c++) {
        var fixed = typed.substring(0, at) + alphabet.charAt(c) + typed.substring(at + 1);
        if (!fixed.equals(typed) && identifier.valid(fixed)) {
          return true;
        }
      }
    }
    return false;
  }

  @Test
  void luhnNumbersPassTheirCheckAndAreAPaymentCardsLength() {
    var drawn = drawn(luhnNumbers());
    assertThat(drawn).allMatch(IdentifiersTest::luhnPasses);
    assertThat(drawn).allMatch(number -> number.length() >= 12 && number.length() <= 19);
    assertThat(drawn).anyMatch(number -> number.length() == 19);
    assertThat(smallest(luhnNumbers())).isEqualTo("value = \"000000000000\"");
  }

  @Test
  void ibansPassTheirCheck() {
    var drawn = drawn(ibans());
    assertThat(drawn).allMatch(IdentifiersTest::ibanPasses);
    assertThat(drawn)
        .extracting(iban -> iban.substring(0, 2))
        .containsAll(List.of("DE", "GB", "NL", "AT", "IE", "CH", "DK", "LU"));
    assertThat(drawn)
        .filteredOn(iban -> iban.startsWith("DE"))
        .allMatch(iban -> iban.length() == 22);
    assertThat(drawn)
        .filteredOn(iban -> iban.startsWith("GB"))
        .allMatch(iban -> iban.length() == 22);
    // the country with the fewest characters to draw, Dutch, and its bank code of As
    assertThat(smallest(ibans())).isEqualTo("value = \"NL54AAAA0000000000\"");
  }

  @Test
  void anIbanStopsAtGermanyWhenItLowersThereFirst() {
    // a choice is raised only as one before it drops, and the country comes first, so a failure
    // that
    // reaches Germany's 0s stays German
    var stops = new java.util.TreeSet<String>();
    for (long seed = 1; seed <= 120; seed++) {
      stops.add(smallest(ibans(), seed));
    }
    assertThat(stops)
        .containsExactly("value = \"DE36000000000000000000\"", "value = \"NL54AAAA0000000000\"");
  }

  @Test
  void isinsAndIsbnsPassTheirChecks() {
    assertThat(drawn(isins()))
        .allMatch(IdentifiersTest::isinPasses)
        .allMatch(isin -> isin.length() == 12);
    assertThat(drawn(isbns()))
        .allMatch(IdentifiersTest::isbnPasses)
        .allMatch(isbn -> isbn.length() == 13);
    assertThat(smallest(isbns())).isEqualTo("value = \"9780000000002\"");
  }

  @Test
  void aMistypedIdentifierIsOneCharacterOffAndFailsItsCheck() {
    for (var identifier : Identifier.values()) {
      for (var typed : drawn(new IdentifierDomain(identifier, true))) {
        assertThat(identifier.valid(typed)).as("%s", typed).isFalse();
        assertThat(oneOff(identifier, typed)).as("%s is one character off", typed).isTrue();
      }
    }
    assertThat(drawn(luhnNumbers().mistyped())).noneMatch(IdentifiersTest::luhnPasses);
    assertThat(drawn(ibans().mistyped())).noneMatch(IdentifiersTest::ibanPasses);
  }
}
