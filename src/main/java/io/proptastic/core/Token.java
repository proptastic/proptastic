package io.proptastic.core;

import io.proptastic.Internal;
import java.util.Arrays;
import java.util.Optional;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * A replay token, a counterexample in one word: {@code pt1_50f2b393_1_0_1_1_0_1_0_1_0_1_z3}. {@code
 * pt1} is its form, then the check, the 8 hex digits of a new counterexample's id, then each
 * choice's value without its bound, a run of zeros written once, {@code z3}, and the tz database's
 * version when the input drew a region zone, {@code tz2026e}. It's all lower-case letters, digits
 * and {@code _}, so no shell needs it quoted and a double click selects it whole.
 *
 * <p>A replay draws each choice under the test's own domains, which give back the bounds, so the
 * check, made of the choices with their bounds, says whether they're the domains the token was
 * found under ({@link #fits}).
 */
@Internal
public final class Token {
  /** The longest token a failure's {@code replay:} line shows; an event has any. */
  public static final int SHOWN_AT_MOST = 1_000;

  /** The most choices a token holds: past any try's, and a short word can't ask for more memory. */
  static final int CHOICES_AT_MOST = 1_000_000;

  private static final String FORM = "pt1";

  /** What only a token starts with, of this form or a later one. */
  private static final Pattern ANY_FORM = Pattern.compile("pt[0-9]+_.*");

  /** A tz database's version, as a token holds one. */
  private static final Pattern VERSION = Pattern.compile("[0-9a-z]{1,20}");

  private static final Pattern WHOLE =
      Pattern.compile(
          FORM
              + "_(?<check>[0-9a-f]{8})(?<choices>(?:_z?[0-9]{1,20})*)(?:_tz(?<tzdb>[0-9a-z]{1,20}))?");

  private final String check;
  private final long[] values;
  private final @Nullable String tzdb;

  private Token(String check, long[] values, @Nullable String tzdb) {
    this.check = check;
    this.values = values;
    this.tzdb = tzdb;
  }

  /**
   * The token for {@code property}'s input {@code choices}, drawn under the tz database {@code
   * tzdb} if it drew a region zone, left out when it isn't a version a token can hold; none for
   * more choices than a token holds.
   */
  public static Optional<Token> of(String property, TypedChoices choices, @Nullable String tzdb) {
    return choices.size() > CHOICES_AT_MOST
        ? Optional.empty()
        : Optional.of(new Token(check(property, choices), choices.values(), written(tzdb)));
  }

  private static @Nullable String written(@Nullable String tzdb) {
    return tzdb != null && VERSION.matcher(tzdb).matches() ? tzdb : null;
  }

  /** Whether {@code said} means to be a token, of this form or a later one, whole or not. */
  public static boolean looksLike(String said) {
    return ANY_FORM.matcher(said).matches();
  }

  /** Reads a token exactly as {@link #text} writes it; none for anything else. */
  public static Optional<Token> parse(String said) {
    var whole = WHOLE.matcher(said);
    if (!whole.matches()) {
      return Optional.empty();
    }
    try {
      var values = values(whole.group("choices"));
      var token = new Token(whole.group("check"), values, whole.group("tzdb"));
      // one way to write each: no leading zero, and every run of zeros as one
      return token.text().equals(said) ? Optional.of(token) : Optional.empty();
    } catch (NumberFormatException e) {
      return Optional.empty();
    }
  }

  /** The values {@code said} holds, {@code _1_z3_7}; an unfit number or too many is refused. */
  private static long[] values(String said) {
    var parts = said.isEmpty() ? new String[0] : said.substring(1).split("_");
    var values = new long[Math.min(parts.length, CHOICES_AT_MOST)];
    int size = 0;
    for (var part : parts) {
      int zeros = part.startsWith("z") ? Integer.parseInt(part.substring(1)) : 1;
      if (zeros > CHOICES_AT_MOST - size) {
        throw new NumberFormatException("more choices than a token holds");
      }
      if (size + zeros > values.length) {
        values = Arrays.copyOf(values, Math.min(CHOICES_AT_MOST, 2 * (size + zeros)));
      }
      if (!part.startsWith("z")) {
        values[size] = Long.parseUnsignedLong(part);
      }
      size += zeros;
    }
    return Arrays.copyOf(values, size);
  }

  /** The choices to replay, each with no bound: the domains that draw them give it. */
  public TypedChoices choices() {
    return TypedChoices.untyped(values);
  }

  /** The tz database the input was found under, if it drew a region zone. */
  public @Nullable String tzdb() {
    return tzdb;
  }

  /**
   * Whether {@code property} drew this token's input: {@code drawn} starts with its choices, value
   * for value, and with their bounds they make its check. A stateful run may draw past them, where
   * the run that failed stopped.
   */
  public boolean fits(String property, TypedChoices drawn) {
    return startsAs(drawn)
        && drawn.size() >= values.length
        && check(property, drawn.slice(0, values.length)).equals(check);
  }

  /** Whether {@code drawn}, a try's choices so far, are this token's as far as both go. */
  public boolean startsAs(TypedChoices drawn) {
    int both = Math.min(values.length, drawn.size());
    return Arrays.equals(values, 0, both, drawn.values(), 0, both);
  }

  /** How many choices it holds. */
  public int size() {
    return values.length;
  }

  private static String check(String property, TypedChoices choices) {
    return Store.hash(property, choices.text()).substring(1);
  }

  /** The token as an error names it, however long: its form and check, {@code pt1_50f2b393_…}. */
  public String shown() {
    return FORM + "_" + check + (values.length == 0 ? "" : "_…");
  }

  /** The token: {@code pt1_50f2b393_1_0_1_z3}. */
  public String text() {
    var out = new StringBuilder(FORM).append('_').append(check);
    int at = 0;
    while (at < values.length) {
      int zeros = at;
      while (zeros < values.length && values[zeros] == 0) {
        zeros++;
      }
      if (zeros - at > 1) {
        out.append("_z").append(zeros - at);
        at = zeros;
      } else {
        out.append('_').append(Long.toUnsignedString(values[at]));
        at++;
      }
    }
    return tzdb == null ? out.toString() : out.append("_tz").append(tzdb).toString();
  }

  @Override
  public String toString() {
    return text();
  }
}
