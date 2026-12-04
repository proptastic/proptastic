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
        shortsByType(),
        charactersByType(),
        decimalsToCents(),
        uuidsAny(),
        datesInExcelSerials());
  }

  private static Entry integersAnyInt() {
    return new Entry(
        "integers()",
        "any `int`",
        "0",
        integers(),
        List.<Measure<?>>of(
            share("0", (Integer number) -> number == 0),
            share("−128 to 128", (Integer number) -> Math.abs((long) number) <= 128),
            share("`Integer.MAX_VALUE`", (Integer number) -> number == Integer.MAX_VALUE),
            share("`Integer.MIN_VALUE`", (Integer number) -> number == Integer.MIN_VALUE)));
  }

  private static Entry integersBounded() {
    return new Entry(
        "integers().atLeast(1).atMost(10_000)",
        "an `int` within its bounds",
        "the bound nearest 0, here 1",
        integers().atLeast(1).atMost(10_000),
        List.<Measure<?>>of(
            share("1", (Integer number) -> number == 1),
            share("1 to 4", (Integer number) -> number <= 4),
            share("1 to 256", (Integer number) -> number <= 256),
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
            share("`Long.MAX_VALUE`", (Long number) -> number == Long.MAX_VALUE),
            share("`Long.MIN_VALUE`", (Long number) -> number == Long.MIN_VALUE)));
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
            share(
                "a whole number",
                (Double number) -> Double.isFinite(number) && number == Math.rint(number))));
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
            share(
                "a whole number",
                (Float number) -> Float.isFinite(number) && number == Math.rint(number))));
  }

  private static Entry bytesAny() {
    return new Entry(
        "bytes()",
        "a `byte[]`, each byte 0x00 to 0xFF, its ends often; empty, all zero or all 0xFF as edges",
        "the empty array, each byte toward 0",
        bytes(),
        List.<Measure<?>>of(
            share("empty", (byte[] data) -> data.length == 0),
            average("bytes, on average", (byte[] data) -> data.length),
            share("all 0xFF, and not empty", (byte[] data) -> data.length > 0 && allFf(data))));
  }

  private static boolean allFf(byte[] data) {
    for (var each : data) {
      if (each != (byte) 0xFF) {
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
            share("empty", String::isEmpty), share("padded", (String text) -> text.endsWith("="))));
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
                "−128 to 128",
                (BigInteger number) -> number.abs().intValue() <= 128 && number.bitLength() < 9),
            share("past 64 bits", (BigInteger number) -> number.bitLength() > 63),
            share(
                "-2^127, the far end",
                (BigInteger number) -> number.equals(BigInteger.ONE.shiftLeft(127).negate()))));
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
            average(
                "characters, on average", (String text) -> text.codePointCount(0, text.length())),
            share(
                "any character past `U+FFFF`",
                (String text) -> text.codePoints().anyMatch(point -> point > 0xFFFF))));
  }

  private static Entry stringsFromAnAlphabet() {
    return new Entry(
        "strings().from(\"ACGT\")",
        "strings of the alphabet's characters only",
        "the empty string, each character toward the first, `A`",
        strings().from("ACGT"),
        List.<Measure<?>>of(
            share("empty", String::isEmpty), average("characters, on average", String::length)));
  }

  private static Entry listsOfIntegers() {
    return new Entry(
        "lists(integers())",
        "lists, each element drawn from the domain given",
        "the empty list, each element shrunk too",
        lists(integers()),
        List.<Measure<?>>of(
            share("empty", (List<Integer> list) -> list.isEmpty()),
            average("elements, on average", (List<Integer> list) -> list.size()),
            share("over 30 elements", (List<Integer> list) -> list.size() > 30)));
  }

  private static Entry setsOfIntegers() {
    return new Entry(
        "sets(integers())",
        "sets of distinct elements",
        "the empty set",
        sets(integers()),
        List.<Measure<?>>of(
            share("empty", (java.util.Set<Integer> set) -> set.isEmpty()),
            average("elements, on average", (java.util.Set<Integer> set) -> set.size())));
  }

  private static Entry mapsOfStringsToIntegers() {
    return new Entry(
        "maps(strings(), integers())",
        "maps of distinct keys, each to a value",
        "the empty map",
        maps(strings(), integers()),
        List.<Measure<?>>of(
            share("empty", (Map<String, Integer> map) -> map.isEmpty()),
            average("entries, on average", (Map<String, Integer> map) -> map.size())));
  }

  private static Entry optionalsOfIntegers() {
    return new Entry(
        "optionals(integers())",
        "a value from the domain given, or none",
        "`Optional.empty()`",
        optionals(integers()),
        List.<Measure<?>>of(share("empty", (Optional<Integer> maybe) -> maybe.isEmpty())));
  }

  private static Entry datesAny() {
    return new Entry(
        "dates()",
        "a `LocalDate` in 1900-01-01 to 2100-12-31, a calendar edge about one try in five",
        "Monday 2001-01-01, or the bound nearest it",
        dates(),
        List.<Measure<?>>of(
            share("2001-01-01", (LocalDate day) -> day.equals(LocalDate.of(2001, 1, 1))),
            share(
                "1900-01-01 or 2100-12-31, the ends",
                (LocalDate day) ->
                    day.equals(LocalDate.of(1900, 1, 1)) || day.equals(LocalDate.of(2100, 12, 31))),
            share(
                "29 February",
                (LocalDate day) -> day.getMonthValue() == 2 && day.getDayOfMonth() == 29),
            share("the 29th to the 31st of a month", (LocalDate day) -> day.getDayOfMonth() >= 29),
            share(
                "28 December to 4 January",
                (LocalDate day) ->
                    (day.getMonthValue() == 12 && day.getDayOfMonth() >= 28)
                        || (day.getMonthValue() == 1 && day.getDayOfMonth() <= 4))));
  }

  private static Entry datesWeekdays() {
    return new Entry(
        "dates().excluding(SATURDAY, SUNDAY)",
        "a weekday in 1900 to 2100, never a weekend, drawn by its index among the weekdays",
        "Monday 2001-01-01, the weekday nearest it",
        dates().excluding(SATURDAY, SUNDAY),
        List.<Measure<?>>of(
            share("a Saturday or a Sunday", (LocalDate day) -> day.getDayOfWeek().getValue() > 5),
            share("a Monday", (LocalDate day) -> day.getDayOfWeek() == DayOfWeek.MONDAY),
            share("a Friday", (LocalDate day) -> day.getDayOfWeek() == DayOfWeek.FRIDAY),
            share("a month's first or last weekday", (LocalDate day) -> firstOrLastWeekday(day))));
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
            share("before noon", (LocalTime time) -> time.isBefore(LocalTime.NOON))));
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
                "29 February",
                (LocalDateTime time) -> time.getMonthValue() == 2 && time.getDayOfMonth() == 29),
            share(
                "the 29th to the 31st of a month",
                (LocalDateTime time) -> time.getDayOfMonth() >= 29)));
  }

  private static Entry instantsAny() {
    return new Entry(
        "instants()",
        "an `Instant` in 1900 to 2100, a date and a time in UTC",
        "2001-01-01T00:00:00Z",
        instants(),
        List.<Measure<?>>of(
            share("before 1970", (Instant instant) -> instant.isBefore(Instant.EPOCH)),
            share(
                "a whole second",
                (Instant instant) -> instant.truncatedTo(ChronoUnit.SECONDS).equals(instant))));
  }

  private static Entry durationsAny() {
    return new Entry(
        "durations()",
        "a signed `Duration` up to 73,414 days either way, an edge about one try in five",
        "zero",
        durations(),
        List.<Measure<?>>of(
            share("zero", (Duration length) -> length.isZero()),
            share("negative", (Duration length) -> length.isNegative()),
            share(
                "23 hours, a day or 25 hours, either way",
                (Duration length) ->
                    List.of(Duration.ofHours(23), Duration.ofDays(1), Duration.ofHours(25))
                        .contains(length.abs())),
            share(
                "under a minute",
                (Duration length) -> length.abs().compareTo(Duration.ofMinutes(1)) < 0)));
  }

  private static Entry offsetsAny() {
    return new Entry(
        "offsets()",
        "a `ZoneOffset` in whole minutes from -18:00 to +18:00",
        "UTC",
        offsets(),
        List.<Measure<?>>of(
            share("UTC", (ZoneOffset offset) -> offset.getTotalSeconds() == 0),
            share("a whole hour", (ZoneOffset offset) -> offset.getTotalSeconds() % 3600 == 0),
            share(
                "beyond -12:00 to +14:00",
                (ZoneOffset offset) ->
                    offset.getTotalSeconds() < -12 * 3600
                        || offset.getTotalSeconds() > 14 * 3600)));
  }

  private static Entry dateTimesInZones() {
    return new Entry(
        "dateTimes().inZones(offsets())",
        "a `ZonedDateTime`: a date-time, then a zone it's placed in",
        "2001-01-01T00:00Z, UTC",
        dateTimes().inZones(offsets()),
        List.<Measure<?>>of(
            share("in UTC", (ZonedDateTime time) -> time.getOffset().getTotalSeconds() == 0)));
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
                "not a whole hour from UTC",
                (java.time.ZoneId zone) ->
                    zone.getRules().getStandardOffset(java.time.Instant.EPOCH).getTotalSeconds()
                            % 3600
                        != 0)));
  }

  private static Entry dateTimesInRegionZones() {
    return new Entry(
        "dateTimes().inZones(zones())",
        "a `ZonedDateTime` in a region zone, its transitions as edges",
        "2001-01-01T00:00Z[UTC]",
        dateTimes().inZones(zones()),
        List.<Measure<?>>of(
            share("within a day of a transition", CatalogueTest::nearATransition),
            share(
                "the later offset of a repeated hour",
                (ZonedDateTime time) -> !time.equals(time.withEarlierOffsetAtOverlap()))));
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
            share("`Short.MIN_VALUE`", (Short number) -> number == Short.MIN_VALUE)));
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
            share("past ASCII", (Character character) -> character > 127)));
  }

  private static Entry decimalsToCents() {
    return new Entry(
        "decimals().places(2)",
        "a `BigDecimal` of 0 to 2 places, its unscaled value in 64 bits, an edge about one try in five",
        "fewer places, then zero",
        decimals().places(2),
        List.<Measure<?>>of(
            share("zero", (BigDecimal amount) -> amount.signum() == 0),
            share("a whole number", (BigDecimal amount) -> amount.scale() == 0),
            share("2 places", (BigDecimal amount) -> amount.scale() == 2),
            share(
                "a tie, ending in 5",
                (BigDecimal amount) ->
                    amount.scale() > 0
                        && amount.unscaledValue().abs().mod(BigInteger.TEN).intValue() == 5),
            share("negative", (BigDecimal amount) -> amount.signum() < 0)));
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
            share("the fictitious 60, 29 February 1900", (Double serial) -> serial == 60),
            share("0, the day before serial 1", (Double serial) -> serial == 0),
            share("before 61, 1 March 1900", (Double serial) -> serial < 61)));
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
      var shown = new LinkedHashMap<String, Object>();
      shown.put("code", entry.code());
      shown.put("draws", entry.draws());
      shown.put("shrinks", entry.shrinks());
      var provisional = provisionalIn(entry.code());
      if (!provisional.isEmpty()) {
        shown.put("provisional", provisional);
      }
      shown.put("measured", measured(entry));
      domains.add(shown);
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
   * Each measure of {@code entry}'s draws, as the page shows it: a percentage, or an average. Each
   * is tallied as the values are drawn, not kept: 40,000 of a domain's values needn't be.
   */
  private static List<Map<String, String>> measured(Entry entry) {
    var measures = entry.measures();
    var tallies = new double[measures.size()];
    forAll(entry.domain())
        .tries(TRIES)
        .seed(0x5eedL)
        .check(
            value -> {
              for (int at = 0; at < tallies.length; at++) {
                tallies[at] += amount(measures.get(at), value);
              }
            });
    var measured = new ArrayList<Map<String, String>>();
    for (int at = 0; at < tallies.length; at++) {
      var measure = measures.get(at);
      double mean = tallies[at] / TRIES;
      var value = measure.holds() != null ? "%.1f%%".formatted(100 * mean) : "%.1f".formatted(mean);
      var shown = new LinkedHashMap<String, String>();
      shown.put("label", measure.label());
      shown.put("value", value);
      measured.add(shown);
    }
    return measured;
  }

  /** What one drawn value adds to {@code measure}'s tally: 1 or 0 for a share, else its number. */
  @SuppressWarnings("unchecked")
  private static <T> double amount(Measure<T> measure, Object value) {
    var drawn = (T) value;
    var holds = measure.holds();
    if (holds != null) {
      return holds.test(drawn) ? 1 : 0;
    }
    return Objects.requireNonNull(measure.average()).apply(drawn).doubleValue();
  }
}
