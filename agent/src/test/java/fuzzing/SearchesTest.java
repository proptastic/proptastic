package fuzzing;

import static io.proptastic.Proptastic.bytes;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.bounds.Bounds.atLeast;
import static io.proptastic.bounds.Bounds.atMost;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import codec.HeaderReader;
import codec.HeaderTest;
import codec.OtherReaders;
import io.proptastic.CoverageAccess;
import io.proptastic.Domain;
import io.proptastic.Fuzzing;
import io.proptastic.SearchAccess;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Setting;
import io.proptastic.core.Settings;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * The searches on the fuzzing page (docs/src/content/docs/concepts/fuzzing.mdx), run as they ran:
 * random tries and coverage-guided searches of codec's header reader, each from its own seed, on
 * JDK 25 with the agent counting codec's branches, as proptastic fuzz's worker searches it.
 * docs/src/data/fuzzing.json holds what they did, which the page shows, and this test fails while
 * the file differs from what they do now: {@code -Pdocs.write=true} writes it again; read the diff.
 *
 * <p>A search is the same from the same seed, so every count here is the same on every machine:
 * only how long it took isn't, and nothing here says that. Each try's input is followed through the
 * header, how many of the magic bytes it starts with, so the page can show how far each search got
 * and when.
 */
class SearchesTest {
  /** How many searches of each kind: each from its own seed, 0x1 on. */
  private static final int SEEDS = 10;

  /** How many random tries each random search makes. */
  private static final int RANDOM_TRIES = 1_000_000;

  /** How many searches of each other reader, and how many tries each. */
  private static final int OTHER_SEEDS = 5;

  private static final int OTHER_TRIES = 50_000;

  /** Far longer than any search here takes: one that runs out of it fails the test. */
  private static final Duration BUDGET = Duration.ofMinutes(2);

  /** The magic bytes, which each step into the header matches one more of. */
  private static final int[] MAGIC = {0xCA, 0xFE, 0xBA, 0xBE};

  /** Where a try got: 0 to 4 magic bytes, then 5 for a count of 0 blocks, the bug. */
  private static final int STEPS = 6;

  @AfterEach
  void asBefore() {
    System.clearProperty(Settings.SEED);
    System.clearProperty(Setting.TRIES.property());
  }

  @Test
  void theSearchesAreWhatThePageShows() throws IOException {
    // The reader's classes loaded first, so no search counts the branches of their loading, then
    // in this order, so the branches loaded are the reader's when its searches are counted.
    assertEquals(
        1, HeaderReader.read(HexFormat.of().parseHex("cafebabe0101")).orElseThrow().blocks());
    var random = new ArrayList<Search>();
    for (int seed = 1; seed <= SEEDS; seed++) {
      random.add(random(seed));
    }
    var guided = new ArrayList<Search>();
    for (int seed = 1; seed <= SEEDS; seed++) {
      guided.add(guided(seed));
    }
    assertThePropertyItselfSearchesTheSame(guided.get(0));
    var built = new ArrayList<Search>();
    for (int seed = 1; seed <= SEEDS; seed++) {
      built.add(built(seed));
    }
    built.forEach(search -> assertTrue(search.found(), "random headers didn't find it"));
    var signed = new ArrayList<Search>();
    var whole = new ArrayList<Search>();
    for (int seed = 1; seed <= OTHER_SEEDS; seed++) {
      signed.add(capped(seed, OtherReaders::blockSizeSigned));
      whole.add(capped(seed, OtherReaders::blockSizeWhole));
    }
    random.forEach(search -> assertFalse(search.found(), "a random search found it"));
    guided.forEach(search -> assertTrue(search.found(), "a guided search didn't find it"));
    assertWritten(json(random, guided, built, signed, whole));
    assertThePageSays(random, guided, built, signed, whole);
  }

  /** Each count the page's prose gives is what the searches did. */
  private static void assertThePageSays(
      List<Search> random,
      List<Search> guided,
      List<Search> built,
      List<Search> signed,
      List<Search> whole)
      throws IOException {
    var page =
        Files.readString(setting("docs.dir").resolve("concepts/fuzzing.mdx"))
            .replaceAll("\\s+", " ");
    long fewest = guided.stream().mapToLong(Search::tries).min().orElseThrow();
    long most = guided.stream().mapToLong(Search::tries).max().orElseThrow();
    var branches = random.stream().map(Search::branches).distinct().toList();
    assertEquals(1, branches.size(), "every random search reached as many branches");
    var said =
        List.of(
            "within the first %,d tries".formatted(furthest(random, 1)),
            "by try %,d".formatted(furthest(random, 2)),
            "None found `CA FE BA` in a million tries",
            "between try %,d and try %,d".formatted(fewest, most),
            "from %,d to %,d tries".formatted(fewest, most),
            "took %s times what another did".formatted(WORDS.get((int) (most / fewest))),
            "by its %s try".formatted(ordinal(guided.get(0).first().get(1))),
            "reached %d of the reader's branches".formatted(branches.get(0)),
            "found the bug reached %d or %d"
                .formatted(
                    guided.stream().mapToInt(Search::branches).min().orElseThrow(),
                    guided.stream().mapToInt(Search::branches).max().orElseThrow()),
            "That search took %,d tries".formatted(commandsTries()),
            "each within %,d tries"
                .formatted(built.stream().mapToLong(Search::tries).max().orElseThrow()),
            "%s guided searches of %,d tries each".formatted(WORDS.get(signed.size()), OTHER_TRIES),
            "found the bug in every one, in %,d to %,d tries"
                .formatted(
                    signed.stream().mapToLong(Search::tries).min().orElseThrow(),
                    signed.stream().mapToLong(Search::tries).max().orElseThrow()),
            "%s searches of %,d tries each found it in none"
                .formatted(WORDS.get(whole.size()), OTHER_TRIES));
    for (var claim : said) {
      assertTrue(page.contains(claim), "the fuzzing page says: " + claim);
    }
    assertTrue(built.stream().allMatch(Search::found), "headers built whole found it");
    assertTrue(signed.stream().allMatch(Search::found), "the signed reader's searches found it");
    assertTrue(whole.stream().noneMatch(Search::found), "the whole int's searches didn't");
  }

  /** The tries proptastic fuzz's own capture of its search of this reader says it took. */
  private static long commandsTries() throws IOException {
    var capture = Files.readString(setting("docs.cli").resolve("docs/fuzz.md"));
    var after = FAILED_AFTER.matcher(capture);
    assertTrue(after.find(), "docs/src/data/cli/docs/fuzz.md shows a search that found it");
    return Long.parseLong(after.group(1).replace(",", ""));
  }

  private static final List<String> WORDS =
      List.of(
          "no",
          "one",
          "two",
          "three",
          "four",
          "Five",
          "six",
          "seven",
          "eight",
          "nine",
          "ten",
          "eleven",
          "twelve",
          "thirteen",
          "fourteen",
          "fifteen",
          "sixteen",
          "seventeen",
          "eighteen",
          "nineteen",
          "twenty");

  /** The latest try any of {@code searches} first reached {@code step} at. */
  private static long furthest(List<Search> searches, int step) {
    return searches.stream().mapToLong(search -> search.first().get(step)).max().orElseThrow();
  }

  private static String ordinal(long n) {
    long tens = n % 100;
    String suffix =
        tens >= 11 && tens <= 13
            ? "th"
            : switch ((int) (n % 10)) {
              case 1 -> "st";
              case 2 -> "nd";
              case 3 -> "rd";
              default -> "th";
            };
    return n + suffix;
  }

  /** One input: how many of the magic bytes it starts with, then 5 for a count of 0 blocks. */
  static int step(byte[] bytes) {
    int matched = 0;
    while (matched < MAGIC.length
        && matched < bytes.length
        && Byte.toUnsignedInt(bytes[matched]) == MAGIC[matched]) {
      matched++;
    }
    return matched == MAGIC.length && bytes.length > 4 && bytes[4] == 0 ? 5 : matched;
  }

  /** The property's domain, as HeaderTest has it. */
  static Domain<byte[]> anyBytes() {
    return bytes().ofSize(atLeast(6), atMost(12));
  }

  /**
   * A search's end: whether it found the bug, its tries, the branches it reached and the inputs it
   * kept, and the try each step into the header was first reached at, 0 for never.
   */
  record Search(
      long seed,
      boolean found,
      long tries,
      int branches,
      long loaded,
      List<byte[]> kept,
      List<Long> first,
      String counterexample) {}

  /** What the running search's inputs did, try by try. */
  static final class Followed {
    static long tries;
    static long[] first = new long[STEPS];

    static void reset() {
      tries = 0;
      first = new long[STEPS];
    }

    /** Forgets what tries after the search's last did: the shrinker's. */
    static void searchEnded(long last) {
      for (int each = 0; each < STEPS; each++) {
        first[each] = first[each] > last ? 0 : first[each];
      }
      tries = last;
    }

    static void saw(byte[] bytes) {
      tries++;
      int reached = step(bytes);
      for (int each = 1; each <= reached; each++) {
        if (first[each] == 0) {
          first[each] = tries;
        }
      }
    }
  }

  /**
   * The page's property, named as it is, so a random run of it draws what HeaderTest's draws with
   * the same seed, and followed try by try. {@code abstract}, so JUnit runs none of it.
   */
  abstract static class Drawn {
    @Test
    void anyBytesReadAsAHeaderOrNone() {
      forAll(anyBytes())
          .allow("nondeterministic", "this counts the tries it's given")
          .check(bytes -> {
            SearchAccess.nextInput();
            Followed.saw(bytes);
            HeaderReader.read(bytes);
          });
    }
  }

  /** {@value #RANDOM_TRIES} random tries from {@code seed}, the branches they reached added up. */
  private static Search random(long seed) {
    System.setProperty(Settings.SEED, "0x" + Long.toHexString(seed));
    System.setProperty(Setting.TRIES.property(), Integer.toString(RANDOM_TRIES));
    Followed.reset();
    CoverageAccess.clear();
    String counterexample = "";
    try {
      run(Drawn::anyBytesReadAsAHeaderOrNone);
    } catch (PropertyFailure failure) {
      counterexample = shrunk(failure);
    }
    int branches = CoverageAccess.passed();
    System.clearProperty(Settings.SEED);
    System.clearProperty(Setting.TRIES.property());
    return new Search(
        seed,
        !counterexample.isEmpty(),
        Followed.tries,
        branches,
        CoverageAccess.added(),
        List.of(),
        firsts(),
        counterexample);
  }

  /** A coverage-guided search from {@code seed}, until it finds the bug. */
  private static Search guided(long seed) {
    Fuzzing.arm(new Fuzzing.Plan(null, seed, BUDGET, progress -> {}));
    Followed.reset();
    String counterexample = "";
    try {
      run(Drawn::anyBytesReadAsAHeaderOrNone);
    } catch (PropertyFailure failure) {
      counterexample = shrunk(failure);
    }
    var result = Fuzzing.result().orElseThrow();
    var progress = result.progress();
    // shrinking runs the property again after the search, so only the search's tries count
    Followed.searchEnded(progress.tries());
    if (result.found()) {
      assertEquals(progress.tries(), Followed.first[5], "the last try found the bug");
    }
    var kept = result.kept().stream().map(choices -> SearchAccess.drawn(anyBytes(), choices));
    return new Search(
        seed,
        result.found(),
        progress.tries(),
        progress.edgesReached(),
        progress.edgesLoaded(),
        kept.toList(),
        firsts(),
        counterexample);
  }

  /** The first search, run on HeaderTest's own property, ends as the followed one did. */
  private static void assertThePropertyItselfSearchesTheSame(Search first) {
    Fuzzing.arm(new Fuzzing.Plan(null, first.seed(), BUDGET, progress -> {}));
    String counterexample = "";
    try {
      run(HeaderTest::anyBytesReadAsAHeaderOrNone, new HeaderTest());
    } catch (PropertyFailure failure) {
      counterexample = shrunk(failure);
    }
    var result = Fuzzing.result().orElseThrow();
    assertTrue(result.found(), "HeaderTest's property found it");
    assertEquals(first.tries(), result.progress().tries(), "HeaderTest's search took as many");
    assertEquals(first.counterexample(), counterexample);
  }

  /** Random tries of headers built whole, HeaderTest's own property, from {@code seed}. */
  private static Search built(long seed) {
    System.setProperty(Settings.SEED, "0x" + Long.toHexString(seed));
    String counterexample = "";
    long tries = 0;
    try {
      run(HeaderTest::anyHeaderReadsOrNone, new HeaderTest());
    } catch (PropertyFailure failure) {
      counterexample = shrunk(failure);
      var after = FAILED_AFTER.matcher(failure.getMessage());
      assertTrue(after.find(), failure.getMessage());
      tries = Long.parseLong(after.group(1).replace(",", ""));
    }
    System.clearProperty(Settings.SEED);
    return new Search(
        seed, !counterexample.isEmpty(), tries, 0, 0, List.of(), List.of(), counterexample);
  }

  private static final Pattern FAILED_AFTER = Pattern.compile("failed after ([\\d,]+) tr(?:y|ies)");

  /** A guided search of {@code reader} from {@code seed}, stopped at {@value #OTHER_TRIES}. */
  private static Search capped(long seed, Consumer<byte[]> reader) {
    Fuzzing.arm(new Fuzzing.Plan(null, seed, BUDGET, progress -> {}));
    Followed.reset();
    String counterexample = "";
    try {
      forAll(anyBytes())
          .check(bytes -> {
            Followed.saw(bytes);
            if (Followed.tries == OTHER_TRIES) {
              Fuzzing.stop();
            }
            reader.accept(bytes);
          });
    } catch (PropertyFailure failure) {
      counterexample = shrunk(failure);
    }
    var progress = Fuzzing.result().orElseThrow().progress();
    Followed.searchEnded(progress.tries());
    return new Search(
        seed,
        !counterexample.isEmpty(),
        progress.tries(),
        progress.edgesReached(),
        progress.edgesLoaded(),
        List.of(),
        firsts(),
        counterexample);
  }

  /** The try each step was first reached at, 0 for never. */
  private static List<Long> firsts() {
    return LongStream.of(Followed.first).boxed().toList();
  }

  /** Runs a property's test method on an instance of its own. */
  private static <T> void run(Consumer<T> test, T on) {
    test.accept(on);
  }

  private static void run(Consumer<Drawn> test) {
    run(test, new Drawn() {});
  }

  /** {@code bytes = HexFormat.of().parseHex("cafebabe0000")}'s value, as a failure shows it. */
  private static String shrunk(PropertyFailure failure) {
    return failure
        .getMessage()
        .lines()
        .filter(line -> line.contains("shrunk counterexample:"))
        .map(line -> line.substring(line.indexOf(':') + 1).strip())
        .findFirst()
        .orElse("?");
  }

  /** {@code json} is docs/src/data/fuzzing.json, or with {@code docs.write} becomes it. */
  private static void assertWritten(String json) throws IOException {
    var file = setting("docs.data").resolve("fuzzing.json");
    if (Boolean.getBoolean("docs.write")) {
      Files.writeString(file, json);
    }
    assertEquals(
        json,
        Files.exists(file) ? Files.readString(file) : "",
        "docs/src/data/fuzzing.json is stale: run just docs-output, and read the diff");
  }

  private static String json(
      List<Search> random,
      List<Search> guided,
      List<Search> built,
      List<Search> signed,
      List<Search> whole) {
    var out = new StringBuilder("{\n");
    out.append("  \"source\": \"Generated by fuzzing.SearchesTest: `just docs-output` writes it")
        .append(" again.\",\n");
    out.append("  \"steps\": [\"no magic byte\", \"CA\", \"CA FE\", \"CA FE BA\",")
        .append(" \"CA FE BA BE\", \"0 blocks\"],\n");
    out.append("  \"random\": ").append(searches(random, RANDOM_TRIES)).append(",\n");
    out.append("  \"guided\": ").append(searches(guided, 0)).append(",\n");
    out.append("  \"built\": ").append(searches(built, 100)).append(",\n");
    out.append("  \"signed\": ").append(searches(signed, OTHER_TRIES)).append(",\n");
    out.append("  \"whole\": ").append(searches(whole, OTHER_TRIES)).append("\n}\n");
    return out.toString();
  }

  private static String searches(List<Search> searches, int tries) {
    var lines =
        searches.stream()
            .map(search -> "      " + search(search))
            .collect(Collectors.joining(",\n"));
    var found = searches.stream().filter(Search::found).count();
    return "{\n    \"tries\": %d,\n    \"searches\": %d,\n    \"found\": %d,\n    \"each\": [\n%s\n    ]\n  }"
        .formatted(tries, searches.size(), found, lines);
  }

  private static String search(Search search) {
    var kept =
        search.kept().stream()
            .map(bytes -> "{\"hex\": \"%s\", \"step\": %d}".formatted(hex(bytes), step(bytes)))
            .collect(Collectors.joining(", "));
    var first = search.first().stream().skip(1).map(String::valueOf);
    return ("{\"seed\": %d, \"found\": %s, \"tries\": %d, \"branches\": %d, \"loaded\": %d,"
            + " \"first\": [%s], \"counterexample\": \"%s\", \"kept\": [%s]}")
        .formatted(
            search.seed(),
            search.found(),
            search.tries(),
            search.branches(),
            search.loaded(),
            first.collect(Collectors.joining(", ")),
            search.counterexample().replace("\"", "\\\""),
            kept);
  }

  private static String hex(byte[] bytes) {
    var pairs = new ArrayList<String>();
    for (var each : bytes) {
      pairs.add(HexFormat.of().withUpperCase().toHexDigits(each));
    }
    return String.join(" ", pairs);
  }

  private static Path setting(String key) {
    return Path.of(Objects.requireNonNull(System.getProperty(key), key + " isn't set"));
  }
}
