package io.proptastic;

import io.proptastic.core.Plain;
import java.math.BigInteger;
import java.util.List;

/**
 * The identifiers the {@code identifiers} module draws (decision 98), each a body and the check
 * that's computed from it, so every value drawn, and every value a failure shrinks to, passes its
 * check: Luhn numbers, IBANs, ISINs and ISBNs.
 */
enum Identifier {
  /** A Luhn number, 12 to 19 digits, as a payment card's: digits, then the Luhn check digit. */
  LUHN("luhnNumbers") {
    @Override
    String body(Source source) {
      var length = SHORTEST_LUHN + (int) source.choice(LONGEST_LUHN - SHORTEST_LUHN);
      return digits(source, length - 1);
    }

    @Override
    String withCheck(String body) {
      return body + luhn(body);
    }

    @Override
    boolean valid(String value) {
      var body = value.substring(0, value.length() - 1);
      return value.equals(withCheck(body));
    }
  },

  /**
   * An IBAN: a country from {@link #IBAN_COUNTRIES}, two check digits by ISO 13616's mod 97, then
   * the country's account number, its BBAN, drawn in its own format.
   */
  IBAN("ibans") {
    @Override
    String body(Source source) {
      var country = IBAN_COUNTRIES.get((int) source.choice(IBAN_COUNTRIES.size() - 1L));
      var bban = new StringBuilder();
      var parts = BBAN_PART.matcher(country.substring(3));
      while (parts.find()) {
        int count = Integer.parseInt(parts.group("count"));
        var alphabet =
            switch (parts.group("kind")) {
              case "n" -> DIGITS;
              case "a" -> LETTERS;
              default -> ALPHANUMERICS;
            };
        bban.append(drawn(source, count, alphabet));
      }
      return country.substring(0, 2) + bban;
    }

    @Override
    String withCheck(String body) {
      var country = body.substring(0, 2);
      var bban = body.substring(2);
      int remainder = mod97(bban + country + "00");
      return country + Plain.format("%02d", 98 - remainder) + bban;
    }

    @Override
    boolean valid(String value) {
      return value.length() > 4 && mod97(value.substring(4) + value.substring(0, 4)) == 1;
    }
  },

  /**
   * An ISIN: a country from {@link #ISIN_COUNTRIES}, nine letters or digits, then a check digit,
   * the Luhn digit of the whole with each letter as its number, A as 10.
   */
  ISIN("isins") {
    @Override
    String body(Source source) {
      var country = ISIN_COUNTRIES.get((int) source.choice(ISIN_COUNTRIES.size() - 1L));
      return country + alphanumerics(source, 9);
    }

    @Override
    String withCheck(String body) {
      return body + luhn(asDigits(body));
    }

    @Override
    boolean valid(String value) {
      return value.equals(withCheck(value.substring(0, value.length() - 1)));
    }
  },

  /** An ISBN-13: 978 or 979, nine digits, then the check digit, digits weighted 1 and 3. */
  ISBN("isbns") {
    @Override
    String body(Source source) {
      return (source.choice(1) == 0 ? "978" : "979") + digits(source, 9);
    }

    @Override
    String withCheck(String body) {
      int sum = 0;
      for (int i = 0; i < body.length(); i++) {
        sum += (body.charAt(i) - '0') * (i % 2 == 0 ? 1 : 3);
      }
      return body + (10 - sum % 10) % 10;
    }

    @Override
    boolean valid(String value) {
      return value.equals(withCheck(value.substring(0, value.length() - 1)));
    }
  };

  /**
   * The IBAN countries, as their code then each part of the BBAN, its length and kind: {@code n}
   * digits, {@code a} capital letters, {@code c} either. Only countries whose BBAN has no national
   * check digit, so a validator that checks one has nothing to refuse.
   */
  static final List<String> IBAN_COUNTRIES =
      List.of(
          "DE 8n10n",
          "GB 4a6n8n",
          "NL 4a10n",
          "AT 5n11n",
          "IE 4a6n8n",
          "CH 5n12c",
          "DK 4n9n1n",
          "LU 3n13c");

  /** A part of a BBAN's format: how many characters, and of which kind. */
  private static final java.util.regex.Pattern BBAN_PART =
      java.util.regex.Pattern.compile("(?<count>[0-9]+)(?<kind>[nac])");

  /** The ISIN countries: those with the most securities, and XS, an international one. */
  static final List<String> ISIN_COUNTRIES = List.of("US", "GB", "DE", "FR", "JP", "CH", "XS");

  static final int SHORTEST_LUHN = 12;
  static final int LONGEST_LUHN = 19;

  private static final String DIGITS = "0123456789";
  private static final String LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
  private static final String ALPHANUMERICS = DIGITS + LETTERS;

  private final String word;

  Identifier(String word) {
    this.word = word;
  }

  /** The word that draws it: {@code luhnNumbers}. */
  String word() {
    return word;
  }

  /** A body drawn from {@code source}: everything but the check. */
  abstract String body(Source source);

  /** {@code body} with its check where the format puts it. */
  abstract String withCheck(String body);

  /** Whether {@code value} passes its check. */
  abstract boolean valid(String value);

  /** The alphabet a character at {@code at} of {@code value} is drawn from: digits or letters. */
  String alphabetAt(String value, int at) {
    char typed = value.charAt(at);
    return Character.isDigit(typed) ? DIGITS : LETTERS;
  }

  /** The Luhn check digit of {@code payload}'s digits. */
  static int luhn(String payload) {
    int sum = 0;
    boolean doubled = true;
    for (int i = payload.length() - 1; i >= 0; i--) {
      int digit = payload.charAt(i) - '0';
      if (doubled) {
        digit *= 2;
        if (digit > 9) {
          digit -= 9;
        }
      }
      sum += digit;
      doubled = !doubled;
    }
    return (10 - sum % 10) % 10;
  }

  /** {@code text} with each letter as its number, A as 10 to Z as 35. */
  static String asDigits(String text) {
    var out = new StringBuilder();
    for (int i = 0; i < text.length(); i++) {
      char each = text.charAt(i);
      out.append(Character.isDigit(each) ? String.valueOf(each) : String.valueOf(each - 'A' + 10));
    }
    return out.toString();
  }

  /** {@code text}, its letters as their numbers, mod 97. */
  static int mod97(String text) {
    return new BigInteger(asDigits(text)).mod(BigInteger.valueOf(97)).intValue();
  }

  private static String digits(Source source, int count) {
    return drawn(source, count, DIGITS);
  }

  private static String alphanumerics(Source source, int count) {
    return drawn(source, count, ALPHANUMERICS);
  }

  /** {@code count} characters of {@code alphabet}, each its first as a counterexample shrinks. */
  private static String drawn(Source source, int count, String alphabet) {
    var out = new StringBuilder(count);
    for (int i = 0; i < count; i++) {
      out.append(alphabet.charAt((int) source.choice(alphabet.length() - 1L)));
    }
    return out.toString();
  }
}
