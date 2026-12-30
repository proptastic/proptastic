package io.proptastic.core;

import io.proptastic.Internal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;

/**
 * How a property runs, read from outside as each property starts, so a runner such as mutastic can
 * change them between runs in one JVM. Each is a {@link Setting}: a system property, else its
 * environment variable.
 *
 * @param token the one input to run, in place of every other, when {@code PROPTASTIC_REPLAY} is a
 *     replay token
 * @param tries how many tries the property makes, corpus entries included unless {@code
 *     corpusCounts} is false
 * @param corpusCounts whether corpus entries count toward {@code tries}; false in the {@code pr}
 *     profile, where every entry runs and then {@code tries} random ones
 */
@Internal
public record Settings(
    OptionalLong seed,
    int tries,
    boolean shrink,
    boolean replay,
    Optional<Token> token,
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
   *   <li>{@code local}: the chain's tries ({@code PROPTASTIC_TRIES} over it), corpus entries first
   *       and counted among them;
   *   <li>{@code pr}: every corpus entry, then the chain's tries ({@code PROPTASTIC_TRIES} over
   *       it), so what was found before never takes the place of a new input;
   *   <li>{@code nightly}: {@value #NIGHTLY_FACTOR} times the chain's tries ({@code
   *       PROPTASTIC_TRIES} over it), corpus first, and each counterexample is added to the corpus,
   *       so a long run's finds make the short runs better.
   * </ul>
   */
  @Internal
  public enum Profile {
    /** Each property's own tries, corpus entries first and counted among them. */
    LOCAL,
    /** Every corpus entry, then each property's own tries. */
    PR,
    /**
     * {@link Settings#NIGHTLY_FACTOR} times each property's tries, each counterexample added to the
     * corpus.
     */
    NIGHTLY
  }

  /** The system property naming the corpus's directory, {@code proptastic.corpus}. */
  public static final String CORPUS = Setting.CORPUS.property();

  /**
   * The system property saying whether failing inputs are added to the corpus, {@code
   * proptastic.corpus.record}.
   */
  public static final String RECORD = Setting.CORPUS_RECORD.property();

  /** The system property for the most time a property may spend, {@code proptastic.budget}. */
  public static final String BUDGET = Setting.BUDGET.property();

  /** The system property naming the {@link Profile}, {@code proptastic.profile}. */
  public static final String PROFILE = Setting.PROFILE.property();

  /** The environment variable naming the {@link Profile}, {@code PROPTASTIC_PROFILE}. */
  public static final String PROFILE_ENV = Setting.PROFILE.env();

  /** A measuring aid: one tab-separated line per property run is appended to this file. */
  public static final String LOG = Setting.LOG.property();

  /** The environment variable for {@link #LOG}, {@code PROPTASTIC_LOG}. */
  public static final String LOG_ENV = Setting.LOG.env();

  /** The corpus directory unless {@code PROPTASTIC_CORPUS} says otherwise. */
  public static final Path CORPUS_BY_DEFAULT = Path.of(".proptastic", "corpus");

  /** How many times the chain's tries the {@code nightly} profile makes. */
  public static final int NIGHTLY_FACTOR = 10;

  /** A measuring aid: the file a mutant's run appends each corpus entry's outcome to. */
  public static final String MATRIX = Setting.CORPUS_MATRIX.property();

  /** The mutant a run is against, as mutastic names it, for {@link #MATRIX}. */
  public static final String MUTANT = Setting.MUTANT.property();

  /** The file {@link #MATRIX} names, if it names one. */
  public static Optional<Path> matrix() {
    return Optional.ofNullable(Setting.CORPUS_MATRIX.value()).map(Path::of);
  }

  /**
   * Whether stale corpus entries that still decode are re-keyed, {@code PROPTASTIC_CORPUS_REKEY}.
   */
  public static final String REKEY = Setting.CORPUS_REKEY.property();

  /** Whether {@link #REKEY} is on. */
  public static boolean rekey() {
    return "true".equals(Setting.CORPUS_REKEY.value());
  }

  /**
   * The system property for how many times each value is drawn afresh, {@code proptastic.redraws}.
   */
  public static final String REDRAWS = Setting.REDRAWS.property();

  /** How many times each value is drawn afresh to tell which mattered, unless said. */
  public static final int REDRAWS_BY_DEFAULT = 20;

  /** The most inputs a search keeps for a property unless said. */
  public static final int FUZZ_KEEP_BY_DEFAULT = 1_000;

  /**
   * The most inputs a coverage-guided search keeps for a property, {@code PROPTASTIC_FUZZ_KEEP}: 0
   * keeps none.
   */
  public static int fuzzKeep() {
    return fuzzKeep(System.getenv());
  }

  /** {@link #fuzzKeep()}, with {@code environment} in place of the process's. */
  static int fuzzKeep(Map<String, String> environment) {
    var said = Setting.FUZZ_KEEP.value(environment);
    if (said == null) {
      return FUZZ_KEEP_BY_DEFAULT;
    }
    try {
      int keep = Integer.parseInt(said);
      if (keep >= 0) {
        return keep;
      }
    } catch (NumberFormatException e) {
      // said as the error below
    }
    throw new IllegalArgumentException(
        Plain.format(
                "proptastic: %s is %s, and takes a whole number: the most inputs a search keeps for a",
                Setting.FUZZ_KEEP.where(), said)
            + " property, or 0 for none");
  }

  /**
   * How many times each value of a shrunk counterexample is drawn afresh to tell which mattered,
   * {@code PROPTASTIC_REDRAWS}: 0 asks for none.
   */
  public static int redraws() {
    return redraws(System.getenv());
  }

  /** {@link #redraws()}, with {@code environment} in place of the process's. */
  static int redraws(Map<String, String> environment) {
    var said = Setting.REDRAWS.value(environment);
    if (said == null) {
      return REDRAWS_BY_DEFAULT;
    }
    try {
      int redraws = Integer.parseInt(said);
      if (redraws >= 0) {
        return redraws;
      }
    } catch (NumberFormatException e) {
      // said as the error below
    }
    throw new IllegalArgumentException(
        Plain.format(
                "proptastic: %s is %s, and takes a whole number: how many times each value is drawn",
                Setting.REDRAWS.where(), said)
            + " afresh, or 0 for none");
  }

  /**
   * How often a {@code require} call may be wrong, about each label in a run, unless said: one in a
   * billion.
   */
  public static final double CERTAINTY_BY_DEFAULT = 1e-9;

  /** The most {@code PROPTASTIC_CERTAINTY} may be: a call wrong one run in 20. */
  public static final double CERTAINTY_AT_MOST = 0.05;

  /**
   * How often a {@code require} call may be wrong, about each label in a run, {@code
   * PROPTASTIC_CERTAINTY}: a chance above 0 and at most {@value #CERTAINTY_AT_MOST}.
   */
  public static double certainty() {
    return certainty(System.getenv());
  }

  /** {@link #certainty()}, with {@code environment} in place of the process's. */
  static double certainty(Map<String, String> environment) {
    var said = Setting.CERTAINTY.value(environment);
    if (said == null) {
      return CERTAINTY_BY_DEFAULT;
    }
    try {
      double chance = Double.parseDouble(said);
      if (chance > 0 && chance <= CERTAINTY_AT_MOST) {
        return chance;
      }
    } catch (NumberFormatException e) {
      // said as the error below
    }
    throw new IllegalArgumentException(
        Plain.format(
                "proptastic: %s is %s, and takes a chance above 0 and at most 0.05: how often a",
                Setting.CERTAINTY.where(), said)
            + " require call may be wrong, such as 1e-9");
  }

  /** Whether every failure on an input prints its replay token, {@code PROPTASTIC_TOKENS}. */
  public static boolean printsTokens() {
    return printsTokens(System.getenv());
  }

  /** {@link #printsTokens()}, with {@code environment} in place of the process's. */
  static boolean printsTokens(Map<String, String> environment) {
    return Setting.TOKENS.on(environment);
  }

  /**
   * Whether a share {@code require} can't tell at the cap fails the property, {@code
   * PROPTASTIC_INCOMPLETE=fail}, or is reported and passes, {@code report}, the default.
   */
  public static boolean incompleteFails() {
    return incompleteFails(System.getenv());
  }

  /** {@link #incompleteFails()}, with {@code environment} in place of the process's. */
  static boolean incompleteFails(Map<String, String> environment) {
    var said = Setting.INCOMPLETE.value(environment);
    if (said == null || said.equals("report")) {
      return false;
    }
    if (said.equals("fail")) {
      return true;
    }
    throw new IllegalArgumentException(
        Plain.format(
            "proptastic: %s is %s, and takes report or fail: what a property does with a share"
                + " require can't tell",
            Setting.INCOMPLETE.where(), said));
  }

  /**
   * Whether a whole number at its type's bound or near a power of two is written by name or in hex,
   * {@code PROPTASTIC_NUMBERS=named}, the default, or in decimal as any other, {@code decimal}.
   */
  public static boolean namesNumbers() {
    return namesNumbers(System.getenv());
  }

  /** {@link #namesNumbers()}, with {@code environment} in place of the process's. */
  static boolean namesNumbers(Map<String, String> environment) {
    var said = Setting.NUMBERS.value(environment);
    if (said == null || said.equals("named")) {
      return true;
    }
    if (said.equals("decimal")) {
      return false;
    }
    throw new IllegalArgumentException(
        Plain.format(
            "proptastic: %s is %s, and takes named or decimal: how a failure writes a whole number"
                + " at its type's bound or near a power of two",
            Setting.NUMBERS.where(), said));
  }

  /** The mutant {@link #MUTANT} names, if it names one. */
  public static Optional<String> mutant() {
    return Optional.ofNullable(Setting.MUTANT.value());
  }

  /** Where a model named without a path is found, {@code models} unless {@link Setting#MODELS}. */
  public static final Path MODELS_BY_DEFAULT = Path.of("models");

  /**
   * Whether a property whose Lean model can't start is skipped rather than failed: as {@code
   * PROPTASTIC_MODEL_UNAVAILABLE_SKIP} says, {@code on} or {@code off}, else on, but off where
   * {@code CI} is set, so a pipeline can't go green with a model unchecked.
   */
  public static boolean modelUnavailableSkips() {
    return modelUnavailableSkips(System.getenv());
  }

  /** {@link #modelUnavailableSkips()}, with {@code environment} in place of the process's. */
  static boolean modelUnavailableSkips(Map<String, String> environment) {
    var said = Setting.MODEL_UNAVAILABLE_SKIP.value(environment);
    if (said == null) {
      var ci = environment.get("CI");
      return ci == null || ci.isEmpty();
    }
    return switch (said) {
      case "on" -> true;
      case "off" -> false;
      default ->
          throw new IllegalArgumentException(
              Plain.format(
                  "proptastic: %s is %s, and takes on or off: whether a property whose Lean model"
                      + " can't start is skipped",
                  Setting.MODEL_UNAVAILABLE_SKIP.where(), said));
    };
  }

  /** The directory models named without a path are in: {@code models/tla}, {@code models/lean}. */
  public static Path models() {
    return Optional.ofNullable(Setting.MODELS.value()).map(Path::of).orElse(MODELS_BY_DEFAULT);
  }

  /** The system property for the seed, {@code proptastic.seed}. */
  public static final String SEED = Setting.SEED.property();

  /** The environment variable for the seed, {@code PROPTASTIC_SEED}. */
  public static final String SEED_ENV = Setting.SEED.env();

  /** The system property for how many tries each property makes, {@code proptastic.tries}. */
  public static final String TRIES = Setting.TRIES.property();

  /** The system property saying whether a failure is shrunk, {@code proptastic.shrink}. */
  public static final String SHRINK = Setting.SHRINK.property();

  /**
   * The system property saying whether the last counterexample is tried first, {@code
   * proptastic.replay}.
   */
  public static final String REPLAY = Setting.REPLAY.property();

  /** The system property for where a run's files go, {@code proptastic.dir}. */
  public static final String DIR = Setting.DIR.property();

  /** Tries per property unless the chain or {@code PROPTASTIC_TRIES} says otherwise. */
  public static final int TRIES_BY_DEFAULT = 100;

  /**
   * A stateful property's tries for each step it can take, unless the chain or {@code
   * PROPTASTIC_TRIES} says otherwise: a bug needs its steps in an order, and the tries that takes
   * grow with the steps there are to pick from.
   */
  public static final int TRIES_FOR_EACH_STEP = 500;

  /** The fewest tries a stateful property makes unless it says, however few its steps. */
  public static final int STATEFUL_TRIES_AT_LEAST = 1_000;

  /**
   * The tries a stateful property with {@code steps} steps to pick from makes unless it says: 500
   * for each, and at least 1,000.
   */
  public static int statefulTries(int steps) {
    return Math.max(STATEFUL_TRIES_AT_LEAST, TRIES_FOR_EACH_STEP * steps);
  }

  /** The most runs shrinking may spend on one counterexample. */
  public static final int SHRINK_BUDGET = 2_000;

  /**
   * The settings for a chain that said {@code tries} and maybe {@code seed}; {@code command} is the
   * host's command for this test, for an error's suggested line.
   */
  public static Settings fromSystem(int tries, OptionalLong seed, Optional<String> command) {
    return from(tries, seed, command, System.getenv());
  }

  /** {@link #fromSystem}, with {@code environment} in place of the process's. */
  static Settings from(
      int tries, OptionalLong seed, Optional<String> command, Map<String, String> environment) {
    namesNumbers(environment); // a value it doesn't take is said now, not in place of a failure
    var profile = outsideProfile(environment);
    var outside = outsideTries(environment);
    int counted =
        switch (profile) {
          case LOCAL, PR -> outside.orElse(tries);
          case NIGHTLY -> outside.orElse(tries * NIGHTLY_FACTOR);
        };
    return new Settings(
        seed.isPresent() ? seed : outsideSeed(command, environment),
        counted,
        !"false".equals(Setting.SHRINK.value(environment)),
        !"false".equals(Setting.REPLAY.value(environment)),
        outsideToken(environment),
        defaultDir(environment),
        SHRINK_BUDGET,
        profile,
        outsideCorpus(environment),
        profile != Profile.PR,
        outsideRecord(profile, environment),
        outsideBudget(environment),
        Optional.ofNullable(Setting.LOG.value(environment)).map(Path::of));
  }

  /**
   * The input {@code PROPTASTIC_REPLAY} names, if it's a token; one cut short, or of a later form,
   * is refused, as running anything else in its place would pass for a replay.
   */
  private static Optional<Token> outsideToken(Map<String, String> environment) {
    var said = Setting.REPLAY.value(environment);
    if (said == null || !Token.looksLike(said)) {
      return Optional.empty();
    }
    var token = Token.parse(said);
    if (token.isEmpty()) {
      throw new IllegalArgumentException(
          Plain.format(
              "proptastic: %s is %s, which isn't a whole replay token: copy all of it from the"
                  + " failure's replay line, pt1_ and what follows",
              Setting.REPLAY.where(), said));
    }
    return token;
  }

  /** The tries {@code PROPTASTIC_TRIES} sets, over every chain's own. */
  private static OptionalInt outsideTries(Map<String, String> environment) {
    var override = Setting.TRIES.value(environment);
    return override == null ? OptionalInt.empty() : OptionalInt.of(Integer.parseInt(override));
  }

  /**
   * Whether counterexamples go into the corpus: as {@code PROPTASTIC_CORPUS_RECORD} says, else
   * nightly only.
   */
  private static boolean outsideRecord(Profile profile, Map<String, String> environment) {
    var record = Setting.CORPUS_RECORD.value(environment);
    return record == null ? profile == Profile.NIGHTLY : "true".equals(record);
  }

  private static Profile outsideProfile(Map<String, String> environment) {
    var said = Setting.PROFILE.value(environment);
    if (said == null) {
      return Profile.LOCAL;
    }
    try {
      return Profile.valueOf(said.toUpperCase(java.util.Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException(
          Plain.format(
              "proptastic: the profile is %s, which isn't one. Profiles are local, pr and nightly.",
              said),
          e);
    }
  }

  private static Optional<Path> outsideCorpus(Map<String, String> environment) {
    var said = Setting.CORPUS.value(environment);
    if (said == null) {
      return Optional.of(CORPUS_BY_DEFAULT);
    }
    return switch (said.toLowerCase(java.util.Locale.ROOT)) {
      case "off", "false", "none" -> Optional.empty();
      default -> Optional.of(Path.of(said));
    };
  }

  private static final java.util.regex.Pattern DURATION =
      java.util.regex.Pattern.compile("(?<amount>[0-9]+)(?<unit>ms|s|m|h)");

  private static Optional<Duration> outsideBudget(Map<String, String> environment) {
    return Optional.ofNullable(Setting.BUDGET.value(environment)).map(Settings::parseDuration);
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
          Plain.format(
              "proptastic: the budget is %s, which isn't a duration. Write it as 500ms, 2s, 1m, 1h or PT2S.",
              said),
          e);
    }
  }

  /** A budget as a person would say it: {@code 50ms}, {@code 2s}. */
  public static String said(Duration budget) {
    long ms = budget.toMillis();
    return ms % 1000 == 0 ? ms / 1000 + "s" : ms + "ms";
  }

  private static OptionalLong outsideSeed(
      Optional<String> command, Map<String, String> environment) {
    var said = Setting.SEED.value(environment);
    if (said == null) {
      return OptionalLong.empty();
    }
    try {
      return OptionalLong.of(parseSeed(said));
    } catch (NumberFormatException e) {
      throw new IllegalArgumentException(badSeed(Setting.SEED.where(), said, command), e);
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
    var line = command.map(known -> Host.rerun(known, fix)).orElse(SEED_ENV + "=" + fix);
    var out = new StringBuilder();
    out.append("proptastic: ")
        .append(where)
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

  private static Path defaultDir(Map<String, String> environment) {
    var said = Setting.DIR.value(environment);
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
