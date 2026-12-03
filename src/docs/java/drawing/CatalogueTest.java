package drawing;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.proptastic.Domain;
import io.proptastic.core.Settings;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

  private static List<Entry> catalogue() {
    return List.of(
        new Entry(
            "integers()",
            "any `int`",
            "0",
            integers(),
            List.<Measure<?>>of(
                share("0", (Integer n) -> n == 0),
                share("−128 to 128", (Integer n) -> Math.abs((long) n) <= 128),
                share("`Integer.MAX_VALUE`", (Integer n) -> n == Integer.MAX_VALUE),
                share("`Integer.MIN_VALUE`", (Integer n) -> n == Integer.MIN_VALUE))),
        new Entry(
            "integers().atLeast(1).atMost(10_000)",
            "an `int` within its bounds",
            "the bound nearest 0, here 1",
            integers().atLeast(1).atMost(10_000),
            List.<Measure<?>>of(
                share("1", (Integer n) -> n == 1),
                share("1 to 4", (Integer n) -> n <= 4),
                share("1 to 256", (Integer n) -> n <= 256),
                share("10,000, the far end", (Integer n) -> n == 10_000))),
        new Entry(
            "longs()",
            "any `long`",
            "0",
            longs(),
            List.<Measure<?>>of(
                share("0", (Long n) -> n == 0),
                share("`Long.MAX_VALUE`", (Long n) -> n == Long.MAX_VALUE),
                share("`Long.MIN_VALUE`", (Long n) -> n == Long.MIN_VALUE))),
        new Entry(
            "doubles()",
            "any `double`, `NaN` and the infinities among them",
            "a whole number, `0.0` if it can",
            doubles(),
            List.<Measure<?>>of(
                share("`NaN`", (Double n) -> Double.isNaN(n)),
                share("an infinity", (Double n) -> Double.isInfinite(n)),
                share("a whole number", (Double n) -> Double.isFinite(n) && n == Math.rint(n)))),
        new Entry(
            "booleans()",
            "`false` or `true`",
            "`false`",
            booleans(),
            List.<Measure<?>>of(share("`true`", (Boolean b) -> b))),
        new Entry(
            "elements(\"buy\", \"sell\", \"hold\")",
            "one of the values given",
            "the first",
            elements("buy", "sell", "hold"),
            List.<Measure<?>>of(
                share("`\"buy\"`", (String s) -> s.equals("buy")),
                share("`\"hold\"`", (String s) -> s.equals("hold")))),
        new Entry(
            "strings()",
            "any string, every Unicode code point among its characters",
            "the empty string, each character toward `a`",
            strings(),
            List.<Measure<?>>of(
                share("empty", String::isEmpty),
                average("characters, on average", (String s) -> s.codePointCount(0, s.length())),
                share(
                    "any character past `U+FFFF`",
                    (String s) -> s.codePoints().anyMatch(point -> point > 0xFFFF)))),
        new Entry(
            "strings().from(\"ACGT\")",
            "strings of the alphabet's characters only",
            "the empty string, each character toward the first, `A`",
            strings().from("ACGT"),
            List.<Measure<?>>of(
                share("empty", String::isEmpty),
                average("characters, on average", String::length))),
        new Entry(
            "lists(integers())",
            "lists, each element drawn from the domain given",
            "the empty list, each element shrunk too",
            lists(integers()),
            List.<Measure<?>>of(
                share("empty", (List<Integer> xs) -> xs.isEmpty()),
                average("elements, on average", (List<Integer> xs) -> xs.size()),
                share("over 30 elements", (List<Integer> xs) -> xs.size() > 30))),
        new Entry(
            "sets(integers())",
            "sets of distinct elements",
            "the empty set",
            sets(integers()),
            List.<Measure<?>>of(
                share("empty", (java.util.Set<Integer> xs) -> xs.isEmpty()),
                average("elements, on average", (java.util.Set<Integer> xs) -> xs.size()))),
        new Entry(
            "maps(strings(), integers())",
            "maps of distinct keys, each to a value",
            "the empty map",
            maps(strings(), integers()),
            List.<Measure<?>>of(
                share("empty", (Map<String, Integer> m) -> m.isEmpty()),
                average("entries, on average", (Map<String, Integer> m) -> m.size()))),
        new Entry(
            "optionals(integers())",
            "a value from the domain given, or none",
            "`Optional.empty()`",
            optionals(integers()),
            List.<Measure<?>>of(share("empty", (Optional<Integer> o) -> o.isEmpty()))));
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
      shown.put("measured", measured(entry));
      domains.add(shown);
    }
    var written =
        JsonMapper.shared()
                .writerWithDefaultPrettyPrinter()
                .writeValueAsString(Map.of("tries", TRIES, "seed", "0x5eed", "domains", domains))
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
      measured.add(Map.of("label", measure.label(), "value", value));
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
