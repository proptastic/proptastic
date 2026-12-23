package drawing;

import static io.proptastic.Proptastic.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.time.DayOfWeek.SATURDAY;
import static java.time.DayOfWeek.SUNDAY;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.proptastic.Domain;
import io.proptastic.core.Settings;
import io.proptastic.serials.Serial;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * docs/reference/domains.mdx, the catalogue: for each domain, what it draws and shrinks toward, and
 * how often it draws what, measured here over 40,000 draws with seed {@code 0x5eed} and written to
 * docs/src/data/drawing.json, which the page renders. So every share the catalogue shows is what
 * the code draws; {@code -Pdocs.write=true} measures them again.
 */
class CatalogueTest {
  private static final int TRIES = 40_000;

  /** One domain in the catalogue: the code shown, what it is, and what's measured of it. */
  private record Entry(
      String code, String draws, String shrinks, Domain<?> domain, List<Measure<?>> measures) {}

  /** A share of draws a condition holds for, or an average of a number each draw gives. */
  private record Measure<T>(
      String label,
      @org.jspecify.annotations.Nullable Predicate<T> holds,
      @org.jspecify.annotations.Nullable Function<T, Number> average) {}

  private static <T> Measure<T> share(String label, Predicate<T> holds) {
    return new Measure<>(label, holds, null);
  }

  private static <T> Measure<T> average(String label, Function<T, Number> average) {
    return new Measure<>(label, null, average);
  }

  private static List<Entry> basics() {
    return List.of(
        integersAnyInt(),
        integersBounded(),
        longsAnyLong(),
        bigIntegersAny(),
        doublesAnyDouble(),
        floatsAnyFloat(),
        booleansEither(),
        elementsGiven(),
        stringsAny(),
        stringsFromAnAlphabet(),
        stringsNonBlank(),
        stringsSingleLine(),
        listsOfIntegers(),
        setsOfIntegers(),
        mapsOfStringsToIntegers(),
        optionalsOfIntegers(),
        bytesAny(),
        bytesInBase64());
  }

  /** The catalogue: the numbers, strings and collections, then dates, times and other values. */
  private static List<Entry> catalogue() {
    return java.util.stream.Stream.concat(basics().stream(), values().stream()).toList();
  }

  private static List<Entry> values() {
    return List.of(
        datesAny(),
        datesWeekdays(),
        timesAny(),
        dateTimesAny(),
        instantsAny(),
        durationsAny(),
        offsetsAny(),
        dateTimesInZones(),
        zonesAny(),
        dateTimesInRegionZones(),
        luhnNumbersAny(),
        ibansAny(),
        isbnsMistyped(),
        shortsByType(),
        charactersByType(),
        decimalsToCents(),
        uuidsAny(),
        datesInExcelSerials(),
        pathsAny());
  }

  private static Entry integersAnyInt() {
    return new Entry(
        "integers()",
        "any `int`",
        "0",
        integers(),
        List.<Measure<?>>of(
            share("0", (Integer number) -> number == 0),
            share("another from −128 to 128", (Integer number) -> Math.abs((long) number) <= 128),
            share("`Integer.MAX_VALUE`", (Integer number) -> number == Integer.MAX_VALUE),
            share("`Integer.MIN_VALUE`", (Integer number) -> number == Integer.MIN_VALUE),
            share("any other `int`", (Integer number) -> true)));
  }

  private static Entry integersBounded() {
    return new Entry(
        "integers().atLeast(1).atMost(10_000)",
        "an `int` within its bounds",
        "the bound nearest 0, here 1",
        integers().atLeast(1).atMost(10_000),
        List.<Measure<?>>of(
            share("1", (Integer number) -> number == 1),
            share("2 to 4", (Integer number) -> number <= 4),
            share("5 to 256", (Integer number) -> number <= 256),
            share("257 to 9,999", (Integer number) -> number < 10_000),
            share("10,000, the far end", (Integer number) -> number == 10_000)));
  }

  private static Entry longsAnyLong() {
    return new Entry(
        "longs()",
        "any `long`",
        "0",
        longs(),
        List.<Measure<?>>of(
            share("0", (Long number) -> number == 0),
            share("another from −128 to 128", (Long number) -> number >= -128 && number <= 128),
            share("`Long.MAX_VALUE`", (Long number) -> number == Long.MAX_VALUE),
            share("`Long.MIN_VALUE`", (Long number) -> number == Long.MIN_VALUE),
            share("any other `long`", (Long number) -> true)));
  }

  private static Entry doublesAnyDouble() {
    return new Entry(
        "doubles()",
        "any `double`, `NaN`, the infinities, `-0.0` and the smallest subnormal among them",
        "a whole number, `0.0` if it can",
        doubles(),
        List.<Measure<?>>of(
            share("`NaN`", (Double number) -> Double.isNaN(number)),
            share("an infinity", (Double number) -> Double.isInfinite(number)),
            share("a whole number", (Double number) -> number == Math.rint(number)),
            share("a number with a fraction", (Double number) -> true)));
  }

  private static Entry floatsAnyFloat() {
    return new Entry(
        "floats()",
        "any `float`, `NaN`, the infinities, `-0.0f` and the smallest subnormal among them",
        "a whole number, `0.0f` if it can",
        floats(),
        List.<Measure<?>>of(
            share("`NaN`", (Float number) -> Float.isNaN(number)),
            share("an infinity", (Float number) -> Float.isInfinite(number)),
            share(
                "`Float.MAX_VALUE` or its negative",
                (Float number) -> Math.abs(number) == Float.MAX_VALUE),
            share("another whole number", (Float number) -> number == Math.rint(number)),
            share("a number with a fraction", (Float number) -> true)));
  }

  private static Entry bytesAny() {
    return new Entry(
        "bytes()",
        "a `byte[]`, each byte 0x00 to 0xFF, its ends often; empty, all zero or all 0xFF as edges",
        "the empty array, each byte toward 0",
        bytes(),
        List.<Measure<?>>of(
            share("empty", (byte[] data) -> data.length == 0),
            share("all 0x00", (byte[] data) -> allAre(data, (byte) 0)),
            share("all 0xFF", (byte[] data) -> allAre(data, (byte) 0xFF)),
            share("any other bytes", (byte[] data) -> true),
            average("bytes", (byte[] data) -> data.length)));
  }

  private static boolean allAre(byte[] data, byte value) {
    for (var each : data) {
      if (each != value) {
        return false;
      }
    }
    return true;
  }

  private static Entry bytesInBase64() {
    return new Entry(
        "bytes().inBase64()",
        "the bytes' canonical base64 text, the standard alphabet, padded",
        "the empty string",
        bytes().inBase64(),
        List.<Measure<?>>of(
            share("empty", String::isEmpty),
            share("padded with `=`", (String text) -> text.endsWith("=")),
            share("unpadded, its bytes a multiple of 3", (String text) -> true)));
  }

  private static Entry bigIntegersAny() {
    return new Entry(
        "bigIntegers()",
        "a `BigInteger` from -2^127 to 2^127-1, the range Rust's `i128` has, as two 64-bit choices",
        "0",
        bigIntegers(),
        List.<Measure<?>>of(
            share("0", (BigInteger number) -> number.signum() == 0),
            share(
                "another from −128 to 128",
                (BigInteger number) -> number.abs().compareTo(BigInteger.valueOf(128)) <= 0),
            share("any other within 64 bits", (BigInteger number) -> number.bitLength() <= 63),
            share(
                "-2^127, the far end",
                (BigInteger number) -> number.equals(BigInteger.ONE.shiftLeft(127).negate())),
            share("any other past 64 bits", (BigInteger number) -> true)));
  }

  private static Entry booleansEither() {
    return new Entry(
        "booleans()",
        "`false` or `true`",
        "`false`",
        booleans(),
        List.<Measure<?>>of(
            share("`false`", (Boolean flag) -> !flag), share("`true`", (Boolean flag) -> flag)));
  }

  private static Entry elementsGiven() {
    return new Entry(
        "elements(\"buy\", \"sell\", \"hold\")",
        "one of the values given",
        "the first",
        elements("buy", "sell", "hold"),
        List.<Measure<?>>of(
            share("`\"buy\"`", (String text) -> text.equals("buy")),
            share("`\"sell\"`", (String text) -> text.equals("sell")),
            share("`\"hold\"`", (String text) -> text.equals("hold"))));
  }

  private static Entry stringsAny() {
    return new Entry(
        "strings()",
        "any string, every Unicode code point among its characters",
        "the empty string, each character toward `a`",
        strings(),
        List.<Measure<?>>of(
            share("empty", String::isEmpty),
            share(
                "a character past `U+FFFF` among them",
                (String text) -> text.codePoints().anyMatch(point -> point > 0xFFFF)),
            share("every character up to `U+FFFF`", (String text) -> true),
            average("characters", (String text) -> text.codePointCount(0, text.length()))));
  }

  private static Entry stringsFromAnAlphabet() {
    return new Entry(
        "strings().from(\"ACGT\")",
        "strings of the alphabet's characters only",
        "the empty string, each character toward the first, `A`",
        strings().from("ACGT"),
        List.<Measure<?>>of(
            share("empty", String::isEmpty),
            share("1 to 30 characters", (String text) -> text.length() <= 30),
            share("over 30 characters", (String text) -> true),
            average("characters", String::length)));
  }

  private static Entry stringsNonBlank() {
    return new Entry(
        "strings().nonBlank()",
        "strings with a character that isn't whitespace, built so, never filtered",
        "`a`, each character toward `a`",
        strings().nonBlank(),
        List.<Measure<?>>of(
            share("one character", (String text) -> text.codePointCount(0, text.length()) == 1),
            share(
                "another with whitespace among them",
                (String text) -> text.codePoints().anyMatch(Character::isWhitespace)),
            share("any other string", (String text) -> true),
            average("characters", (String text) -> text.codePointCount(0, text.length()))));
  }

  private static Entry stringsSingleLine() {
    return new Entry(
        "strings().singleLine()",
        "strings with no line break, every other code point among their characters",
        "the empty string, each character toward `a`",
        strings().singleLine(),
        List.<Measure<?>>of(
            share("empty", String::isEmpty),
            share(
                "another with a tab or a space",
                (String text) -> text.indexOf('\t') >= 0 || text.indexOf(' ') >= 0),
            share("any other string", (String text) -> true),
            average("characters", (String text) -> text.codePointCount(0, text.length()))));
  }

  private static Entry listsOfIntegers() {
    return new Entry(
        "lists(integers())",
        "lists, each element drawn from the domain given",
        "the empty list, each element shrunk too",
        lists(integers()),
        List.<Measure<?>>of(
            share("empty", (List<Integer> list) -> list.isEmpty()),
            share("1 to 30 elements", (List<Integer> list) -> list.size() <= 30),
            share("over 30 elements", (List<Integer> list) -> true),
            average("elements", (List<Integer> list) -> list.size())));
  }

  private static Entry setsOfIntegers() {
    return new Entry(
        "sets(integers())",
        "sets of distinct elements",
        "the empty set",
        sets(integers()),
        List.<Measure<?>>of(
            share("empty", (java.util.Set<Integer> set) -> set.isEmpty()),
            share("1 to 30 elements", (java.util.Set<Integer> set) -> set.size() <= 30),
            share("over 30 elements", (java.util.Set<Integer> set) -> true),
            average("elements", (java.util.Set<Integer> set) -> set.size())));
  }

  private static Entry mapsOfStringsToIntegers() {
    return new Entry(
        "maps(strings(), integers())",
        "maps of distinct keys, each to a value",
        "the empty map",
        maps(strings(), integers()),
        List.<Measure<?>>of(
            share("empty", (Map<String, Integer> map) -> map.isEmpty()),
            share("1 to 30 entries", (Map<String, Integer> map) -> map.size() <= 30),
            share("over 30 entries", (Map<String, Integer> map) -> true),
            average("entries", (Map<String, Integer> map) -> map.size())));
  }

  private static Entry optionalsOfIntegers() {
    return new Entry(
        "optionals(integers())",
        "a value from the domain given, or none",
        "`Optional.empty()`",
        optionals(integers()),
        List.<Measure<?>>of(
            share("empty", (Optional<Integer> maybe) -> maybe.isEmpty()),
            share("a value", (Optional<Integer> maybe) -> true)));
  }

  private static Entry datesAny() {
    return new Entry(
        "dates()",
        "a `LocalDate` in 1900-01-01 to 2100-12-31, a calendar edge about one try in five",
        "Monday 2001-01-01, or the bound nearest it",
        dates(),
        List.<Measure<?>>of(
            share(
                "2001-01-01, the anchor", (LocalDate day) -> day.equals(LocalDate.of(2001, 1, 1))),
            share(
                "1900-01-01 or 2100-12-31, the ends",
                (LocalDate day) ->
                    day.equals(LocalDate.of(1900, 1, 1)) || day.equals(LocalDate.of(2100, 12, 31))),
            share(
                "29 February",
                (LocalDate day) -> day.getMonthValue() == 2 && day.getDayOfMonth() == 29),
            share(
                "another day from 28 December to 4 January",
                (LocalDate day) ->
                    (day.getMonthValue() == 12 && day.getDayOfMonth() >= 28)
                        || (day.getMonthValue() == 1 && day.getDayOfMonth() <= 4)),
            share("another 29th to 31st of a month", (LocalDate day) -> day.getDayOfMonth() >= 29),
            share("any other day", (LocalDate day) -> true)));
  }

  private static Entry datesWeekdays() {
    return new Entry(
        "dates().excluding(SATURDAY, SUNDAY)",
        "a weekday in 1900 to 2100, never a weekend, drawn by its index among the weekdays",
        "Monday 2001-01-01, the weekday nearest it",
        dates().excluding(SATURDAY, SUNDAY),
        List.<Measure<?>>of(
            share("a Saturday or a Sunday", (LocalDate day) -> day.getDayOfWeek().getValue() > 5),
            share("a month's first or last weekday", (LocalDate day) -> firstOrLastWeekday(day)),
            share("another Monday", (LocalDate day) -> day.getDayOfWeek() == DayOfWeek.MONDAY),
            share("another Friday", (LocalDate day) -> day.getDayOfWeek() == DayOfWeek.FRIDAY),
            share("any other weekday", (LocalDate day) -> true)));
  }

  private static Entry timesAny() {
    return new Entry(
        "times()",
        "a `LocalTime`, a whole second most tries, a fraction of a second one try in 8",
        "midnight, the fraction first",
        times(),
        List.<Measure<?>>of(
            share("midnight", (LocalTime time) -> time.equals(LocalTime.MIDNIGHT)),
            share(
                "a fraction of a second",
                (LocalTime time) -> time.toNanoOfDay() % 1_000_000_000L != 0),
            share(
                "another whole second before noon",
                (LocalTime time) -> time.isBefore(LocalTime.NOON)),
            share("a whole second from noon on", (LocalTime time) -> true)));
  }

  private static Entry dateTimesAny() {
    return new Entry(
        "dateTimes()",
        "a `LocalDateTime`: a date as `dates()` draws it, then a time on it",
        "2001-01-01T00:00",
        dateTimes(),
        List.<Measure<?>>of(
            share(
                "midnight", (LocalDateTime time) -> time.toLocalTime().equals(LocalTime.MIDNIGHT)),
            share(
                "29 February, after midnight",
                (LocalDateTime time) -> time.getMonthValue() == 2 && time.getDayOfMonth() == 29),
            share(
                "the 29th to the 31st of another month, after midnight",
                (LocalDateTime time) -> time.getDayOfMonth() >= 29),
            share("any other time", (LocalDateTime time) -> true)));
  }

  private static Entry instantsAny() {
    return new Entry(
        "instants()",
        "an `Instant` in 1900 to 2100, a date and a time in UTC",
        "2001-01-01T00:00:00Z",
        instants(),
        List.<Measure<?>>of(
            share(
                "before 1970, a whole second",
                (Instant instant) -> instant.isBefore(Instant.EPOCH) && wholeSecond(instant)),
            share("before 1970, a fraction", (Instant instant) -> instant.isBefore(Instant.EPOCH)),
            share("from 1970, a whole second", (Instant instant) -> wholeSecond(instant)),
            share("from 1970, a fraction", (Instant instant) -> true)));
  }

  private static boolean wholeSecond(Instant instant) {
    return instant.truncatedTo(ChronoUnit.SECONDS).equals(instant);
  }

  private static Entry durationsAny() {
    return new Entry(
        "durations()",
        "a signed `Duration` up to 73,414 days either way, an edge about one try in five",
        "zero",
        durations(),
        List.<Measure<?>>of(
            share("zero", (Duration length) -> length.isZero()),
            share(
                "23 hours, a day or 25 hours, either way",
                (Duration length) ->
                    List.of(Duration.ofHours(23), Duration.ofDays(1), Duration.ofHours(25))
                        .contains(length.abs())),
            share(
                "another under a minute, either way",
                (Duration length) -> length.abs().compareTo(Duration.ofMinutes(1)) < 0),
            share("any other negative", (Duration length) -> length.isNegative()),
            share("any other positive", (Duration length) -> true)));
  }

  private static Entry offsetsAny() {
    return new Entry(
        "offsets()",
        "a `ZoneOffset` in whole minutes from -18:00 to +18:00",
        "UTC",
        offsets(),
        List.<Measure<?>>of(
            share("UTC", (ZoneOffset offset) -> offset.getTotalSeconds() == 0),
            share(
                "beyond -12:00 to +14:00",
                (ZoneOffset offset) ->
                    offset.getTotalSeconds() < -12 * 3600 || offset.getTotalSeconds() > 14 * 3600),
            share(
                "another whole hour", (ZoneOffset offset) -> offset.getTotalSeconds() % 3600 == 0),
            share("any other offset", (ZoneOffset offset) -> true)));
  }

  private static Entry dateTimesInZones() {
    return new Entry(
        "dateTimes().inZones(offsets())",
        "a `ZonedDateTime`: a date-time, then a zone it's placed in",
        "2001-01-01T00:00Z, UTC",
        dateTimes().inZones(offsets()),
        List.<Measure<?>>of(
            share("in UTC", (ZonedDateTime time) -> time.getOffset().getTotalSeconds() == 0),
            share("in another offset", (ZonedDateTime time) -> true)));
  }

  private static Entry zonesAny() {
    return new Entry(
        "zones()",
        "a `ZoneId` from the contract's list of region zones, UTC first",
        "UTC",
        zones(),
        List.<Measure<?>>of(
            share("UTC", (java.time.ZoneId zone) -> zone.getRules().isFixedOffset()),
            share(
                "a zone not a whole hour from UTC",
                (java.time.ZoneId zone) ->
                    zone.getRules().getStandardOffset(java.time.Instant.EPOCH).getTotalSeconds()
                            % 3600
                        != 0),
            share("any other zone", (java.time.ZoneId zone) -> true)));
  }

  private static Entry dateTimesInRegionZones() {
    return new Entry(
        "dateTimes().inZones(zones())",
        "a `ZonedDateTime` in a region zone, its transitions as edges",
        "2001-01-01T00:00Z[UTC]",
        dateTimes().inZones(zones()),
        List.<Measure<?>>of(
            share(
                "the later offset of a repeated hour",
                (ZonedDateTime time) -> !time.equals(time.withEarlierOffsetAtOverlap())),
            share("another within a day of a transition", CatalogueTest::nearATransition),
            share("any other", (ZonedDateTime time) -> true)));
  }

  private static Entry luhnNumbersAny() {
    return new Entry(
        "luhnNumbers()",
        "12 to 19 digits, the last the Luhn check digit of the rest",
        "`\"000000000000\"`",
        luhnNumbers(),
        List.<Measure<?>>of(
            share("16 digits, a card's usual length", (String number) -> number.length() == 16),
            share("another length", (String number) -> true),
            average("digits", (String number) -> number.length())));
  }

  private static Entry ibansAny() {
    return new Entry(
        "ibans()",
        "an IBAN, its check digits by mod 97, from countries whose accounts have no check of their own",
        "the shortest country's, `\"NL54AAAA0000000000\"`, unless it lowers to German first:"
            + " shrinking raises a choice only as one before it drops, and the country comes first,"
            + " so that one stops at"
            + " `\"DE36000000000000000000\"`",
        ibans(),
        List.<Measure<?>>of(
            share(
                "with letters after the country",
                (String iban) -> iban.substring(4).matches(".*[A-Z].*")),
            share("digits only after the country", (String iban) -> true)));
  }

  private static Entry isbnsMistyped() {
    return new Entry(
        "isbns().mistyped()",
        "an ISBN-13 with one digit typed wrong, which its check catches",
        "the first digit wrong, `\"0780000000002\"`",
        isbns().mistyped(),
        List.<Measure<?>>of(
            share("978 at the front", (String isbn) -> isbn.startsWith("978")),
            share("979 at the front", (String isbn) -> isbn.startsWith("979")),
            share("a typo in the prefix", (String isbn) -> true)));
  }

  /** Whether {@code time} is within a day of one of its zone's transitions. */
  private static boolean nearATransition(ZonedDateTime time) {
    var at = time.toInstant();
    var next = time.getZone().getRules().nextTransition(at.minus(Duration.ofDays(1)));
    return next != null && !next.getInstant().isAfter(at.plus(Duration.ofDays(1)));
  }

  private static Entry shortsByType() {
    return new Entry(
        "any(short.class)",
        "a `short`, an integer within its bounds, as `byte` is within its own",
        "0",
        any(short.class),
        List.<Measure<?>>of(
            share("0", (Short number) -> number == 0),
            share("`Short.MAX_VALUE`", (Short number) -> number == Short.MAX_VALUE),
            share("`Short.MIN_VALUE`", (Short number) -> number == Short.MIN_VALUE),
            share("any other `short`", (Short number) -> true)));
  }

  private static Entry charactersByType() {
    return new Entry(
        "any(char.class)",
        "a `char`: a character of the Basic Multilingual Plane in strings' order, never a lone surrogate",
        "`'a'`",
        any(char.class),
        List.<Measure<?>>of(
            share(
                "a letter or digit of ASCII",
                (Character character) -> character < 128 && Character.isLetterOrDigit(character)),
            share("another character of ASCII", (Character character) -> character < 128),
            share("past ASCII", (Character character) -> true)));
  }

  private static Entry decimalsToCents() {
    return new Entry(
        "decimals().places(2)",
        "a `BigDecimal` of 0 to 2 places, its unscaled value in 64 bits, an edge about one try in five",
        "fewer places, then zero",
        decimals().places(2),
        List.<Measure<?>>of(
            share("zero", (BigDecimal amount) -> amount.signum() == 0),
            share("another whole number", (BigDecimal amount) -> amount.scale() == 0),
            share(
                "a tie, ending in 5",
                (BigDecimal amount) ->
                    amount.unscaledValue().abs().mod(BigInteger.TEN).intValue() == 5),
            share("another of 1 place", (BigDecimal amount) -> amount.scale() == 1),
            share("another of 2 places", (BigDecimal amount) -> true)));
  }

  private static Entry uuidsAny() {
    return new Entry(
        "uuids()",
        "a `UUID` of version 4 or 7, its version and variant set by construction",
        "`00000000-0000-4000-8000-000000000000`",
        uuids(),
        List.<Measure<?>>of(
            share("version 4", (UUID id) -> id.version() == 4),
            share("version 7", (UUID id) -> id.version() == 7),
            share(
                "the nil UUID",
                (UUID id) -> id.getMostSignificantBits() == 0 && id.getLeastSignificantBits() == 0),
            share(
                "the max UUID",
                (UUID id) ->
                    id.getMostSignificantBits() == -1 && id.getLeastSignificantBits() == -1)));
  }

  private static Entry datesInExcelSerials() {
    return new Entry(
        "dates().inSerials(Serial.EXCEL_1900)",
        "a date as its serial in Excel's 1900 system, a `double`, and serials no date gives",
        "36892.0, Monday 2001-01-01's serial",
        dates().inSerials(Serial.EXCEL_1900),
        List.<Measure<?>>of(
            share("0, the day before serial 1", (Double serial) -> serial == 0),
            share("the fictitious 60, 29 February 1900", (Double serial) -> serial == 60),
            share("another before 61, 1 March 1900", (Double serial) -> serial < 61),
            share("61 or later", (Double serial) -> true)));
  }

  private static Entry pathsAny() {
    return new Entry(
        "paths()",
        "path text safe on every system: one to five names joined by `/`, a hostile one about one name in four, an edge one try in 8",
        "`\"a\"`",
        paths(),
        List.<Measure<?>>of(
            share("`..` among its names", (String path) -> names(path).contains("..")),
            share(
                "a `.git` in disguise: `.Git`, `git~1`, `.git.` or an ignorable code point",
                (String path) -> names(path).stream().anyMatch(CatalogueTest::disguisedGit)),
            share(
                "a device name, `CON` or `aux.txt`",
                (String path) -> names(path).stream().anyMatch(CatalogueTest::device)),
            share(
                "another hostile name: trailing dots, an accent, a `\\`, past 255 characters",
                (String path) -> names(path).stream().anyMatch(CatalogueTest::otherHostile)),
            share("ordinary names only", (String path) -> true),
            average("names", (String path) -> names(path).size())));
  }

  private static List<String> names(String path) {
    return List.of(path.split("/", -1));
  }

  private static boolean disguisedGit(String name) {
    var visible = name.replaceAll("[\\p{Cf}. ]+$", "").replaceAll("\\p{Cf}", "");
    return !name.equals(".git")
        && (visible.equalsIgnoreCase(".git") || name.equalsIgnoreCase("git~1"));
  }

  private static boolean device(String name) {
    var base = name.contains(".") ? name.substring(0, name.indexOf('.')) : name;
    return base.toUpperCase(java.util.Locale.ROOT).matches("CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9]");
  }

  private static boolean otherHostile(String name) {
    return name.endsWith(".")
        || name.endsWith(" ")
        || !name.chars().allMatch(each -> each < 128)
        || name.contains("\\")
        || name.length() > 255;
  }

  private static boolean firstOrLastWeekday(LocalDate day) {
    var month = day.getMonth();
    return weekdayFrom(day, -1).getMonth() != month || weekdayFrom(day, 1).getMonth() != month;
  }

  private static LocalDate weekdayFrom(LocalDate day, int step) {
    var next = day.plusDays(step);
    while (next.getDayOfWeek().getValue() > 5) {
      next = next.plusDays(step);
    }
    return next;
  }

  @BeforeEach
  void quietly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.CORPUS, "off");
  }

  @AfterEach
  void asBefore() {
    System.clearProperty(Settings.REPLAY);
    System.clearProperty(Settings.CORPUS);
  }

  @Test
  void theCatalogueIsWhatEachDomainDraws() throws IOException {
    var domains = new ArrayList<Map<String, Object>>();
    for (var entry : catalogue()) {
      domains.add(shown(entry));
    }
    var written =
        JsonMapper.shared().writerWithDefaultPrettyPrinter().writeValueAsString(page(domains))
            + "\n";
    var file =
        Path.of(Objects.requireNonNull(System.getProperty("docs.data"), "docs.data isn't set"))
            .resolve("drawing.json");
    if (Boolean.getBoolean("docs.write")) {
      Files.writeString(file, written);
    }
    assertEquals(Files.readString(file), written, "docs/src/data/drawing.json");
  }

  /** {@code entry} as the page's data has it: its words, then its table and its averages. */
  private static Map<String, Object> shown(Entry entry) {
    var shown = new LinkedHashMap<String, Object>();
    shown.put("code", entry.code());
    shown.put("draws", entry.draws());
    shown.put("shrinks", entry.shrinks());
    var provisional = provisionalIn(entry.code());
    if (!provisional.isEmpty()) {
      shown.put("provisional", provisional);
    }
    shown.put("measured", measured(entry));
    var averages = averages(entry);
    if (!averages.isEmpty()) {
      shown.put("averages", averages);
    }
    return shown;
  }

  /**
   * Each table on the page is slices of the draws that add up: its rows sum to 100%, give or take
   * the tenth rounding can cost, read from the page's own data, so a row added by hand that
   * overlaps another, or a table that leaves draws out, fails here.
   */
  @Test
  void everyTableAddsUpToAHundredPercent() throws IOException {
    var file =
        Path.of(Objects.requireNonNull(System.getProperty("docs.data"), "docs.data isn't set"))
            .resolve("drawing.json");
    var drawing = JsonMapper.shared().readTree(Files.readString(file));
    var offTables = new ArrayList<String>();
    for (var domain : drawing.get("domains").values()) {
      double sum = 0;
      for (var row : domain.get("measured").values()) {
        var value = row.get("value").asString();
        sum += Double.parseDouble(value.substring(0, value.length() - 1));
      }
      if (Math.abs(sum - 100) > 0.1) {
        offTables.add(domain.get("code").asString() + " adds up to " + sum + "%");
      }
    }
    assertEquals(List.of(), offTables, "tables whose rows don't add up to 100%");
  }

  /**
   * The contract's provisional words {@code code} calls, in the contract's order: each may change
   * in a minor release (decision 83), which the catalogue says beside the domain.
   */
  static List<String> provisionalIn(String code) {
    var called = new ArrayList<String>();
    for (var word : CONTRACT.get("words").values()) {
      var name = word.get("word").asString();
      boolean provisional =
          word.has("status") && word.get("status").asString().equals("provisional");
      if (provisional && Pattern.compile("(?<![A-Za-z])" + name + "\\(").matcher(code).find()) {
        called.add(name);
      }
    }
    return called;
  }

  private static final JsonNode CONTRACT = contract();

  private static JsonNode contract() {
    var root = Objects.requireNonNull(System.getProperty("docs.root"), "docs.root isn't set");
    try {
      return JsonMapper.shared()
          .readTree(Files.readString(Path.of(root, "contract", "v1.json"), UTF_8));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** The page's data, in the order it reads: how it was measured, then each domain. */
  private static Map<String, Object> page(List<Map<String, Object>> domains) {
    var page = new LinkedHashMap<String, Object>();
    page.put("tries", TRIES);
    page.put("seed", "0x5eed");
    page.put("domains", domains);
    return page;
  }

  /**
   * The table of {@code entry}'s draws, as the page shows it: each draw counted in the first share
   * it fits, so the rows are slices that add up to 100%, rounded so their tenths still do. A draw
   * no share fits fails the catalogue. Each is tallied as the values are drawn, not kept: 40,000 of
   * a domain's values needn't be.
   */
  private static List<Map<String, String>> measured(Entry entry) {
    var shares = entry.measures().stream().filter(measure -> measure.holds() != null).toList();
    var counts = new long[shares.size()];
    forAll(entry.domain())
        .tries(TRIES)
        .seed(0x5eedL)
        .allow("nondeterministic", "this counts what a domain draws")
        .check(value -> counts[slice(shares, value, entry.code())]++);
    var tenths = Shares.tenths(counts, TRIES);
    var measured = new ArrayList<Map<String, String>>();
    for (int at = 0; at < shares.size(); at++) {
      measured.add(
          row(shares.get(at).label(), "%d.%d%%".formatted(tenths[at] / 10, tenths[at] % 10)));
    }
    return measured;
  }

  /** The averages of {@code entry}'s draws, shown beside the table: elements, characters. */
  private static List<Map<String, String>> averages(Entry entry) {
    var averages = entry.measures().stream().filter(measure -> measure.holds() == null).toList();
    var totals = new double[averages.size()];
    forAll(entry.domain())
        .tries(TRIES)
        .seed(0x5eedL)
        .check(value -> {
          for (int at = 0; at < totals.length; at++) {
            totals[at] += amount(averages.get(at), value);
          }
        });
    var shown = new ArrayList<Map<String, String>>();
    for (int at = 0; at < totals.length; at++) {
      shown.add(row(averages.get(at).label(), "%.1f".formatted(totals[at] / TRIES)));
    }
    return shown;
  }

  private static Map<String, String> row(String label, String value) {
    var row = new LinkedHashMap<String, String>();
    row.put("label", label);
    row.put("value", value);
    return row;
  }

  /** The first of {@code shares} that {@code value} fits: its row. */
  @SuppressWarnings("unchecked")
  private static int slice(List<Measure<?>> shares, Object value, String code) {
    for (int at = 0; at < shares.size(); at++) {
      var holds = (Predicate<Object>) Objects.requireNonNull(shares.get(at).holds());
      if (holds.test(value)) {
        return at;
      }
    }
    throw new AssertionError(code + " drew " + value + ", which no row of its table holds");
  }

  /** What one drawn value adds to an average's tally: its number. */
  @SuppressWarnings("unchecked")
  private static <T> double amount(Measure<T> measure, Object value) {
    return Objects.requireNonNull(measure.average()).apply((T) value).doubleValue();
  }
}
