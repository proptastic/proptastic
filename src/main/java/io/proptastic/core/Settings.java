package io.proptastic.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import org.jspecify.annotations.Nullable;

/**
 * How a property runs, read from outside as each property starts, so a runner such as mutastic can
 * change them between runs in one JVM.
 *
 * <ul>
 *   <li>{@code proptastic.seed}, else the environment's {@code PROPTASTIC_SEED}: the seed, {@code
 *       0x} and hex digits as failures print it, unless the chain says {@code .seed(n)}; otherwise
 *       a fresh one each run. A bare number is refused, never guessed at;
 *   <li>{@code proptastic.tries}: tries per property, over each {@code .tries(n)};
 *   <li>{@code proptastic.shrink}: {@code false} reports the first counterexample as found;
 *   <li>{@code proptastic.replay}: {@code false} neither replays nor saves failures;
 *   <li>{@code proptastic.dir}: where failures are saved, {@code build/proptastic} by default
 *       ({@code target/proptastic} in a Maven project);
 *   <li>{@code proptastic.corpus}: the corpus directory, {@code .proptastic/corpus} by default, or
 *       {@code off}. Its entries replay before the random tries ({@link Corpus});
 *   <li>{@code proptastic.corpus.record}: {@code true} adds each failing input to the corpus, as
 *       mutastic asks on a mutant's run;
 *   <li>{@code proptastic.budget}: the time a property may spend trying, {@code 500ms}, {@code 2s},
 *       {@code 1m} or {@code PT2S}. When it runs out the property passes, with a note;
 *   <li>{@code proptastic.profile}, else {@code PROPTASTIC_PROFILE}: {@code local} (the default),
 *       {@code pr} or {@code nightly} ({@link Profile}).
 * </ul>
 *
 * @param tries how many tries the property makes, corpus entries included unless {@code
 *     corpusCounts} is false
 * @param corpusCounts whether corpus entries count toward {@code tries}; false in the {@code pr}
 *     profile, where every entry runs and then {@code tries} random ones
 */
public record Settings(
    OptionalLong seed,
    int tries,
    boolean shrink,
    boolean replay,
    Path dir,
    int shrinkBudget,
    Profile profile,
    Optional<Path> corpus,
    boolean corpusCounts,
    boolean record,
    Optional<Duration> budget,
    Optional<Path> log) {

  /**
   * How much a run spends, set from outside so one setting changes a whole suite.
   *
   * <ul>
   *   <li>{@code local}: the chain's tries ({@code proptastic.tries} over it), corpus entries first
   *       and counted among them;
   *   <li>{@code pr}: every corpus entry, then {@code proptastic.tries} random tries, else {@value
   *       #PR_TRIES}, whatever the chain says: cheap, and it still finds what was found before;
   *   <li>{@code nightly}: {@value #NIGHTLY_FACTOR} times the chain's tries ({@code
   *       proptastic.tries} over it), corpus first, and each failure is added to the corpus, so a
   *       long run's finds make the short runs better.
   * </ul>
   */
  public enum Profile {
    LOCAL,
    PR,
    NIGHTLY
  }

  public static final String CORPUS = "proptastic.corpus";
  public static final String RECORD = "proptastic.corpus.record";
  public static final String BUDGET = "proptastic.budget";
  public static final String PROFILE = "proptastic.profile";
  public static final String PROFILE_ENV = "PROPTASTIC_PROFILE";

  /** A measuring aid: one tab-separated line per property run is appended to this file. */
  public static final String LOG = "proptastic.log";

  public static final String LOG_ENV = "PROPTASTIC_LOG";

  /** The corpus directory unless {@code proptastic.corpus} says otherwise. */
  public static final Path CORPUS_BY_DEFAULT = Path.of(".proptastic", "corpus");

  /**
   * Random tries after the corpus in the {@code pr} profile, unless {@code proptastic.tries} says.
   */
  public static final int PR_TRIES = 10;

  /** How many times the chain's tries the {@code nightly} profile makes. */
  public static final int NIGHTLY_FACTOR = 10;

  /** A measuring aid: the file a mutant's run appends each corpus entry's outcome to. */
  public static final String MATRIX = "proptastic.corpus.matrix";

  /** The mutant a run is against, as mutastic names it, for {@link #MATRIX}. */
  public static final String MUTANT = "proptastic.mutant";

  /** The file {@link #MATRIX} names, if it names one. */
  public static Optional<Path> matrix() {
    var said = System.getProperty(MATRIX);
    return said == null || said.isBlank() ? Optional.empty() : Optional.of(Path.of(said.strip()));
  }

  /** The mutant {@link #MUTANT} names, if it names one. */
  public static Optional<String> mutant() {
    var said = System.getProperty(MUTANT);
    return said == null || said.isBlank() ? Optional.empty() : Optional.of(said.strip());
  }

  public static final String SEED = "proptastic.seed";
  public static final String SEED_ENV = "PROPTASTIC_SEED";
  public static final String TRIES = "proptastic.tries";
  public static final String SHRINK = "proptastic.shrink";
  public static final String REPLAY = "proptastic.replay";
  public static final String DIR = "proptastic.dir";

  /** Tries per property unless the chain or {@code proptastic.tries} says otherwise. */
  public static final int TRIES_BY_DEFAULT = 100;

  /** The most runs shrinking may spend on one failure. */
  public static final int SHRINK_BUDGET = 2_000;

  /**
   * The settings for a chain that said {@code tries} and maybe {@code seed}; {@code command} is the
   * host's command for this test, for an error's suggested line.
   */
  public static Settings fromSystem(int tries, OptionalLong seed, Optional<String> command) {
    var profile = outsideProfile();
    var outside = outsideTries();
    int counted =
        switch (profile) {
          case LOCAL -> outside.orElse(tries);
          case PR -> outside.orElse(PR_TRIES);
          case NIGHTLY -> outside.orElse(tries * NIGHTLY_FACTOR);
        };
    return new Settings(
        seed.isPresent() ? seed : outsideSeed(command),
        counted,
        !"false".equals(System.getProperty(SHRINK)),
        !"false".equals(System.getProperty(REPLAY)),
        defaultDir(),
        SHRINK_BUDGET,
        profile,
        outsideCorpus(),
        profile != Profile.PR,
        outsideRecord(profile),
        outsideBudget(),
        Optional.ofNullable(said(LOG, LOG_ENV)).map(Path::of));
  }

  /** The tries {@code proptastic.tries} sets, over every chain's own. */
  private static OptionalInt outsideTries() {
    var override = System.getProperty(TRIES);
    return override == null || override.isBlank()
        ? OptionalInt.empty()
        : OptionalInt.of(Integer.parseInt(override.strip()));
  }

  /** Whether failures go into the corpus: as {@code proptastic.record} says, else nightly only. */
  private static boolean outsideRecord(Profile profile) {
    var record = System.getProperty(RECORD);
    return record == null ? profile == Profile.NIGHTLY : "true".equals(record.strip());
  }

  /** A system property, else an environment variable; null if neither is set. */
  private static @Nullable String said(String property, String env) {
    var said = System.getProperty(property);
    if (said == null || said.isBlank()) {
      said = System.getenv(env);
    }
    return said == null || said.isBlank() ? null : said.strip();
  }

  private static Profile outsideProfile() {
    var said = said(PROFILE, PROFILE_ENV);
    if (said == null) {
      return Profile.LOCAL;
    }
    try {
      return Profile.valueOf(said.toUpperCase(java.util.Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException(
          "proptastic: the profile is %s, which isn't one. Profiles are local, pr and nightly."
              .formatted(said),
          e);
    }
  }

  private static Optional<Path> outsideCorpus() {
    var said = System.getProperty(CORPUS);
    if (said == null || said.isBlank()) {
      return Optional.of(CORPUS_BY_DEFAULT);
    }
    return switch (said.strip().toLowerCase(java.util.Locale.ROOT)) {
      case "off", "false", "none" -> Optional.empty();
      default -> Optional.of(Path.of(said.strip()));
    };
  }

  private static final java.util.regex.Pattern DURATION =
      java.util.regex.Pattern.compile("(?<amount>[0-9]+)(?<unit>ms|s|m|h)");

  private static Optional<Duration> outsideBudget() {
    var said = System.getProperty(BUDGET);
    if (said == null || said.isBlank()) {
      return Optional.empty();
    }
    return Optional.of(parseDuration(said.strip()));
  }

  /** {@code 500ms}, {@code 2s}, {@code 1m}, {@code 1h}, or ISO-8601's {@code PT2S}. */
  public static Duration parseDuration(String said) {
    var shortForm = DURATION.matcher(said);
    if (shortForm.matches()) {
      long amount = Long.parseLong(shortForm.group("amount"));
      return switch (shortForm.group("unit")) {
        case "ms" -> Duration.ofMillis(amount);
        case "s" -> Duration.ofSeconds(amount);
        case "m" -> Duration.ofMinutes(amount);
        default -> Duration.ofHours(amount);
      };
    }
    try {
      return Duration.parse(said);
    } catch (java.time.format.DateTimeParseException e) {
      throw new IllegalArgumentException(
          "proptastic: the budget is %s, which isn't a duration. Write it as 500ms, 2s, 1m, 1h or PT2S."
              .formatted(said),
          e);
    }
  }

  /** A budget as a person would say it: {@code 50ms}, {@code 2s}. */
  public static String said(Duration budget) {
    long ms = budget.toMillis();
    return ms % 1000 == 0 ? ms / 1000 + "s" : ms + "ms";
  }

  private static OptionalLong outsideSeed(Optional<String> command) {
    var said = System.getProperty(SEED);
    var where = SEED;
    if (said == null || said.isBlank()) {
      said = System.getenv(SEED_ENV);
      where = SEED_ENV;
    }
    if (said == null || said.isBlank()) {
      return OptionalLong.empty();
    }
    try {
      return OptionalLong.of(parseSeed(said));
    } catch (NumberFormatException e) {
      throw new IllegalArgumentException(badSeed(where, said.strip(), command), e);
    }
  }

  private static final java.util.regex.Pattern HEX =
      java.util.regex.Pattern.compile("0[xX][0-9a-fA-F]{1,16}");

  /**
   * A seed as a failure prints it, {@code 0x5eed}; anything else is a {@link
   * NumberFormatException}.
   */
  public static long parseSeed(String said) {
    var text = said.strip();
    if (!HEX.matcher(text).matches()) {
      throw new NumberFormatException("not a seed: " + text);
    }
    return Long.parseUnsignedLong(text.substring(2), 16);
  }

  /** What a bad seed's error says: what was given, why it isn't a seed, and the line to use. */
  static String badSeed(String where, String said, Optional<String> command) {
    var hex = said.matches("(?i)[0-9a-f]{1,16}");
    var decimal = said.matches("[0-9]{1,19}");
    var fix = hex ? "0x" + said.toLowerCase(java.util.Locale.ROOT) : "0x5eed";
    var line = SEED_ENV + "=" + fix + command.map(known -> " " + known).orElse("");
    var out = new StringBuilder();
    out.append("proptastic: ")
        .append(where.equals(SEED_ENV) ? SEED_ENV : "the system property " + SEED)
        .append(" is ")
        .append(said.isEmpty() ? "empty" : said)
        .append(", which isn't a seed. Seeds are 0x and hex digits, as failures print them.\n  ")
        .append(line);
    if (decimal) {
      out.append("\n  (or ")
          .append(hex(Long.parseUnsignedLong(said)))
          .append(", if ")
          .append(said)
          .append(" was decimal)");
    }
    return out.toString();
  }

  /** A seed as a failure prints it: {@code 0x5eed}. */
  public static String hex(long seed) {
    return "0x" + Long.toHexString(seed);
  }

  /** A seed as Java source, for {@code .seed(…)}: {@code 0x5eed}, or {@code 0x…L} past an int. */
  public static String literal(long seed) {
    return hex(seed) + (seed >= 0 && seed <= Integer.MAX_VALUE ? "" : "L");
  }

  private static Path defaultDir() {
    var said = System.getProperty(DIR);
    if (said != null) {
      return Path.of(said);
    }
    boolean maven =
        Files.exists(Path.of("pom.xml"))
            && !Files.exists(Path.of("build.gradle.kts"))
            && !Files.exists(Path.of("build.gradle"));
    return Path.of(maven ? "target" : "build", "proptastic");
  }
}
