package howsure;

import static io.proptastic.Proptastic.forAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.Setting;
import io.proptastic.core.Settings;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.IntPredicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The dots in "How sure is a pass?": docs/src/data/how-sure.json holds the years each of the
 * page's runs drew, which InputSpace.astro draws, and this test fails while the file differs from
 * what the runs draw now. {@code just docs-output} writes it again; read the diff.
 *
 * <p>The years are drawn again, not guessed: {@link Drawn}'s methods are named as the page's tests
 * are, and proptastic keys a property's random stream on its test's name, so with the page's seed
 * they draw the very years the page's runs drew. To be sure they did, each run's count of tries
 * and of leap years must be what the page's capture of that run says.
 */
class PanelsTest {
  /** The seed every pass on a page runs with. */
  private static final String SEED = "0x5eed";

  /** How many years are drawn to measure what share of draws a stretch of years gets. */
  private static final int MEASURED = 200_000;

  /**
   * The years shaded on the first three panels: about as many draws land there as the bound, so a
   * run's tries would all miss them about 5 times in 100, as the page says.
   */
  private static final Map<String, int[]> REGIONS =
      Map.of(
          "tenTries", new int[] {951, 3000},
          "aHundredTries", new int[] {2701, 2999},
          "aThousandTries", new int[] {2971, 2999});

  /** {@code followed model Calendar.isLeap on 1,000 tries (Java) · outcomes leap 225 · …}. */
  private static final Pattern FOLLOWED =
      Pattern.compile(
          "followed model \\S+ on (?<tries>[\\d,]+) tries \\(Java\\)"
              + " · outcomes leap (?<leap>\\d+) · common (?<common>\\d+)");

  @TempDir Path dir;

  @BeforeEach
  void quietly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.CORPUS, "off");
    System.setProperty(Settings.DIR, dir.toString());
    System.setProperty(Settings.SEED, SEED);
  }

  @AfterEach
  void asBefore() {
    for (var key : List.of(Settings.REPLAY, Settings.CORPUS, Settings.DIR, Settings.SEED)) {
      System.clearProperty(key);
    }
    System.clearProperty(Setting.TRIES.property());
  }

  @Test
  void thePanelsAreWhatThePagesRunsDrew() throws IOException {
    var page = Files.readString(setting("docs.dir").resolve("concepts/how-sure-is-a-pass.mdx"));
    var ten = drawn(10, Drawn::calendarFollowsTheModel);
    var hundred = drawn(100, Drawn::calendarFollowsTheModel);
    var thousand = drawn(1_000, Drawn::calendarFollowsTheModel);
    var runs = new TreeMap<String, Run>();
    runs.put("tenTries", ten);
    runs.put("aHundredTries", hundred);
    runs.put("aThousandTries", thousand);
    runs.put("thisCentury", drawn(1_000, Drawn::thisCentury));
    for (var run : runs.entrySet()) {
      assertMatchesTheCapture(page, run.getKey(), run.getValue());
    }
    assertMoreTriesCarryOn(ten, hundred, thousand);
    assertTrue(
        page.contains(
            "{/* passes: howsure.LeapYearTest#everyYear */}\n```text\n"
                + "followed model Calendar.isLeap on 3,000 tries"),
        "the every-year panel shows 3,000");
    assertWritten(json(runs));
  }

  /** The page says the same test with more tries draws the same years, then more. */
  private static void assertMoreTriesCarryOn(Run ten, Run hundred, Run thousand) {
    assertEquals(ten.years(), hundred.years().subList(0, 10), "more tries carry on the draws");
    assertEquals(hundred.years(), thousand.years().subList(0, 100), "more tries carry on");
  }

  /** {@code json} is docs/src/data/how-sure.json, or with {@code docs.write} becomes it. */
  private static void assertWritten(String json) throws IOException {
    var file = setting("docs.data").resolve("how-sure.json");
    if (Boolean.getBoolean("docs.write")) {
      Files.writeString(file, json);
    }
    assertEquals(
        json,
        Files.exists(file) ? Files.readString(file) : "",
        "docs/src/data/how-sure.json is stale: run just docs-output, and read the diff");
  }

  /** The years a run drew, in order, and how many of them were leap years. */
  private record Run(List<Integer> years) {
    long leap() {
      return years.stream().filter(FixedCalendar::isLeap).count();
    }
  }

  /** What {@code run} draws with {@code tries} tries and the page's seed. */
  private static Run drawn(int tries, Consumer<Drawn> run) {
    System.setProperty(Setting.TRIES.property(), Integer.toString(tries));
    Drawn.YEARS.clear();
    run.accept(new Drawn() {});
    var years = List.copyOf(Drawn.YEARS);
    assertEquals(tries, years.size(), "every try draws a year");
    return new Run(years);
  }

  /** The page's capture of {@code name} counted the same tries and leap years as these dots. */
  private static void assertMatchesTheCapture(String page, String name, Run run) {
    var block =
        Pattern.compile(
                "\\{/\\* passes: howsure\\.LeapYearTest#"
                    + name
                    + " \\*/}\\n```text\\n(?<body>[^`]*)")
            .matcher(page);
    assertTrue(block.find(), "the page shows no pass of " + name);
    var followed = FOLLOWED.matcher(block.group("body"));
    assertTrue(followed.find(), block.group("body"));
    assertEquals(
        run.years().size(), Integer.parseInt(followed.group("tries").replace(",", "")), name);
    assertEquals(run.leap(), Long.parseLong(followed.group("leap")), name + "'s leap years");
  }

  /**
   * The page's tests, named as they are, so each draws what its namesake drew: {@code abstract}, so
   * JUnit runs none of them, only this test, through an instance of its own.
   */
  abstract static class Drawn {
    /** What the last run drew, in order. */
    static final List<Integer> YEARS = new ArrayList<>();

    @Test
    void calendarFollowsTheModel() {
      forAll(LeapYearTest.years())
          .allow("nondeterministic", "this counts what a domain draws")
          .check(YEARS::add);
    }

    @Test
    void thisCentury() {
      forAll(LeapYearTest.yearsThisCentury())
          .allow("nondeterministic", "this counts what a domain draws")
          .check(YEARS::add);
    }
  }

  /** How often each year is drawn from {@link LeapYearTest#years()}, over many draws. */
  private static int[] measured() {
    System.setProperty(Setting.TRIES.property(), Integer.toString(MEASURED));
    var counts = new int[3_001];
    forAll(LeapYearTest.years())
        .allow("nondeterministic", "this counts what a domain draws")
        .check(year -> counts[year]++);
    return counts;
  }

  /** The share of draws {@code counts} measured on years that pass, to two figures, in percent. */
  private static String share(int[] counts, IntPredicate counted) {
    int hits = IntStream.range(1, counts.length).filter(counted).map(year -> counts[year]).sum();
    var percent = new BigDecimal(100.0 * hits / MEASURED);
    return percent.round(new MathContext(2, RoundingMode.HALF_UP)).toPlainString();
  }

  /** The file the page's panels read. */
  private static String json(Map<String, Run> runs) {
    var counts = measured();
    var failing =
        IntStream.rangeClosed(1, 3_000)
            .filter(year -> Calendar.isLeap(year) != FixedCalendar.isLeap(year))
            .boxed()
            .toList();
    var out = new StringBuilder("{\n");
    out.append("  \"source\": \"Generated by howsure.PanelsTest: `just docs-output` writes it")
        .append(" again.\",\n");
    out.append("  \"first\": 1,\n  \"last\": 3000,\n  \"columns\": 100,\n");
    out.append("  \"failing\": ").append(failing).append(",\n");
    out.append("  \"failingShare\": \"").append(share(counts, failing::contains)).append("\",\n");
    out.append("  \"runs\": {\n");
    var lines = new ArrayList<String>();
    for (var run : runs.entrySet()) {
      lines.add(run(run.getKey(), run.getValue(), failing, counts));
    }
    out.append(String.join(",\n", lines)).append("\n  }\n}\n");
    return out.toString();
  }

  /** One run: its tries, each year it drew and how often, and what it hit. */
  private static String run(String name, Run run, List<Integer> failing, int[] measured) {
    var counts = new TreeMap<Integer, Integer>();
    run.years().forEach(year -> counts.merge(year, 1, Integer::sum));
    var drawn =
        counts.entrySet().stream()
            .map(year -> "[" + year.getKey() + "," + year.getValue() + "]")
            .collect(Collectors.joining(","));
    var out = new StringBuilder();
    out.append("    \"").append(name).append("\": {\n");
    out.append("      \"tries\": ").append(run.years().size()).append(",\n");
    out.append("      \"leap\": ").append(run.leap()).append(",\n");
    out.append("      \"different\": ").append(counts.size()).append(",\n");
    var hitFailing = run.years().stream().filter(failing::contains).count();
    out.append("      \"hitFailing\": ").append(hitFailing).append(",\n");
    var centuries = run.years().stream().filter(year -> year % 100 == 0).count();
    out.append("      \"centuries\": ").append(centuries).append(",\n");
    out.append(region(name, run, measured));
    out.append("      \"drawn\": [").append(drawn).append("]\n    }");
    return out.toString();
  }

  /** The shaded years of a run's panel, their share of draws and the tries that hit them. */
  private static String region(String name, Run run, int[] measured) {
    var region = REGIONS.get(name);
    if (region == null) {
      return "";
    }
    long hits = run.years().stream().filter(year -> within(year, region)).count();
    assertMissedFiveTimesInAHundred(name, run.years().size(), measured, region);
    return "      \"region\": { \"from\": %d, \"to\": %d, \"share\": \"%s\", \"hits\": %d },\n"
        .formatted(region[0], region[1], share(measured, year -> within(year, region)), hits);
  }

  /**
   * The page says {@code tries} tries would all miss the shaded years only 5 times in 100: {@code
   * (1 - share)^tries}, the share measured, rounds to that.
   */
  private static void assertMissedFiveTimesInAHundred(
      String name, int tries, int[] measured, int[] region) {
    int landed = IntStream.rangeClosed(region[0], region[1]).map(year -> measured[year]).sum();
    double missedEveryTry = Math.pow(1 - (double) landed / MEASURED, tries);
    assertEquals(
        5,
        Math.round(100 * missedEveryTry),
        name + "'s shaded years: every try misses them " + missedEveryTry + " of the time");
  }

  private static boolean within(int year, int[] region) {
    return year >= region[0] && year <= region[1];
  }

  private static Path setting(String key) {
    return Path.of(Objects.requireNonNull(System.getProperty(key), key + " isn't set"));
  }
}
