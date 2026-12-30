package io.proptastic.core;

import io.proptastic.Internal;
import java.util.Locale;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Every setting proptastic reads from outside the code, declared once: the library reads each
 * through {@link #value()}, and the docs' Settings page is generated from this table, so the two
 * can't disagree.
 *
 * <p>Each setting is an environment variable, {@code PROPTASTIC_SEED}, as in every edition. Java
 * also reads it as a system property named from it, {@code proptastic.seed}, which wins over the
 * variable; a blank one counts as unset. Each setting's text is Markdown, for the page.
 */
@Internal
public enum Setting {
  /** {@code PROPTASTIC_SEED}: the seed every random try is drawn from. */
  SEED(
      "PROPTASTIC_SEED",
      Group.RUN,
      "`0x` and up to 16 hex digits, as a failure prints it",
      "a new seed each run",
      "The seed every random try is drawn from, so a run can be repeated. A bare number such as"
          + " `12345` is refused, with the hex form to use. A property's own `.seed(…)` wins over"
          + " it."),
  /** {@code PROPTASTIC_TRIES}: how many tries each property makes, over its own. */
  TRIES(
      "PROPTASTIC_TRIES",
      Group.RUN,
      "a whole number",
      "the property's `.tries(…)`, else " + Settings.TRIES_BY_DEFAULT + ", or more if stateful",
      "How many tries each property makes. It wins over every property's `.tries(…)`, and over"
          + " what the profile would make. A stateful property that doesn't say makes "
          + Settings.TRIES_FOR_EACH_STEP
          + " for each step it can take, and at least "
          + Plain.format("%,d", Settings.STATEFUL_TRIES_AT_LEAST)
          + "."),
  /** {@code PROPTASTIC_SHRINK}: whether a failure is shrunk. */
  SHRINK(
      "PROPTASTIC_SHRINK",
      Group.RUN,
      "`false` turns it off",
      "on",
      "Whether a failure is shrunk. Off, the first failing input is reported as it was found,"
          + " under `counterexample:`."),
  /**
   * {@code PROPTASTIC_REDRAWS}: how many times each value of a shrunk counterexample is drawn
   * afresh.
   */
  REDRAWS(
      "PROPTASTIC_REDRAWS",
      Group.RUN,
      "a whole number, `0` turns it off",
      String.valueOf(Settings.REDRAWS_BY_DEFAULT),
      "How many times each value of a shrunk counterexample is drawn afresh, the others held, to"
          + " tell which values mattered: one that fails every time is named under `fails for"
          + " any:`. More draws make that surer, and a failure slower to report. When a filter"
          + " rejects more than half of them, the value is left out."),
  /**
   * {@code PROPTASTIC_PROFILE}: how much a run spends, {@code local}, {@code pr} or {@code
   * nightly}.
   */
  PROFILE(
      "PROPTASTIC_PROFILE",
      Group.RUN,
      "`local`, `pr` or `nightly`",
      "`local`",
      "How much a run spends. `local` makes each property's tries. `pr` runs every corpus entry,"
          + " then each property's tries. `nightly` makes "
          + Settings.NIGHTLY_FACTOR
          + " times each property's tries, and adds each counterexample to the corpus."),
  /** {@code PROPTASTIC_BUDGET}: the most time a property may spend trying. */
  BUDGET(
      "PROPTASTIC_BUDGET",
      Group.RUN,
      "a duration: `500ms`, `2s`, `1m`, `1h`, or ISO-8601's `PT2S`",
      "none",
      "The most time a property may spend trying. When it runs out, the property passes, and"
          + " prints how many tries it made."),
  /** {@code PROPTASTIC_CERTAINTY}: how sure {@code require} must be about a label's share. */
  CERTAINTY(
      "PROPTASTIC_CERTAINTY",
      Group.RUN,
      "a chance above 0 and at most 0.05: `1e-9`, `0.001`",
      "`1e-9`",
      "How sure `require` must be before it calls a label's share enough or too rare: the most"
          + " chance it may be wrong, about each label in a run. Unsure, the run draws more tries,"
          + " doubling up to 64 times those asked; still unsure, the share is incomplete. A larger"
          + " chance is told sooner, and wrong more often."),
  /** {@code PROPTASTIC_INCOMPLETE}: whether a share still unsure is reported or fails. */
  INCOMPLETE(
      "PROPTASTIC_INCOMPLETE",
      Group.RUN,
      "`report` or `fail`",
      "`report`",
      "What a property does with a `require` share still unsure at 64 times its tries: `report`"
          + " passes it and prints which labels are incomplete and how sure it got; `fail` fails"
          + " it, for CI."),
  /**
   * {@code PROPTASTIC_REPLAY}: whether the last run's counterexample is tried first, or the one
   * input to run.
   */
  REPLAY(
      "PROPTASTIC_REPLAY",
      Group.FILES,
      "`false` turns it off, or a failure's replay token, `pt1_…`",
      "on",
      "Whether the counterexample a property's last run saved is tried first. Off, counterexamples"
          + " are neither replayed nor saved. A replay token, from a failure's `replay:` line, runs"
          + " that one input and nothing else."),
  /** {@code PROPTASTIC_DIR}: where counterexamples, events and {@code properties.json} go. */
  DIR(
      "PROPTASTIC_DIR",
      Group.FILES,
      "a directory",
      "`build/proptastic`, or `target/proptastic` in a Maven project",
      "Where counterexamples, events and the run's `properties.json` go."),
  /** {@code PROPTASTIC_CORPUS}: the corpus's directory, or {@code off}. */
  CORPUS(
      "PROPTASTIC_CORPUS",
      Group.FILES,
      "a directory, or `off`",
      "`.proptastic/corpus`",
      "The corpus: inputs kept from past counterexamples, which run before the random tries. `off`"
          + " runs none."),
  /** {@code PROPTASTIC_CORPUS_RECORD}: whether each failing input is added to the corpus. */
  CORPUS_RECORD(
      "PROPTASTIC_CORPUS_RECORD",
      Group.FILES,
      "`true` or `false`",
      "`true` in the `nightly` profile, else `false`",
      "Whether each failing input is added to the corpus."),
  /**
   * {@code PROPTASTIC_CORPUS_REKEY}: whether a stale corpus entry that still decodes is written
   * again under the domains as they are now.
   */
  CORPUS_REKEY(
      "PROPTASTIC_CORPUS_REKEY",
      Group.FILES,
      "`true` or `false`",
      "`false`",
      "Whether each stale corpus entry, kept under the property's domains as they were, is written"
          + " again under them as they are now when its choices still decode the same: drawn in"
          + " order, each under the bound it was found with, none left over, and no filter"
          + " rejecting it. One that doesn't stays stale. `proptastic corpus --prune` sets it,"
          + " then drops the entries still stale."),
  /**
   * {@code PROPTASTIC_FUZZ_KEEP}: the most inputs a coverage-guided search keeps for a property.
   */
  FUZZ_KEEP(
      "PROPTASTIC_FUZZ_KEEP",
      Group.FILES,
      "a whole number, `0` keeps none",
      "`1000`",
      "The most inputs a coverage-guided search keeps for a property in `.proptastic/fuzz/`. Past"
          + " it, the least useful go first: those the last search found reached nothing new, then"
          + " those that first reached the fewest features, the longest first."),
  /** {@code PROPTASTIC_MODELS}: where a model named without a path is found. */
  MODELS(
      "PROPTASTIC_MODELS",
      Group.FILES,
      "a directory",
      "`models`",
      "Where a model named without a path is found: `spec(\"Reserve\", …)` reads the graph"
          + " `tla/Reserve.dot` under it, and `lean(\"Trading\")` runs the program Lake built in"
          + " `lean`, named `trading`."),
  /** {@code PROPTASTIC_TLC}: the path to TLC's {@code tla2tools.jar}. */
  TLC(
      "PROPTASTIC_TLC",
      Group.FILES,
      "the path to TLC's `tla2tools.jar`",
      "none",
      "TLC, the TLA+ model checker. A spec with no graph beside it is followed by TLC traces:"
          + " TLC judges every step the runs took, and without it the pass says the steps weren't"
          + " checked. A failure to follow a spec runs it on the state the code reached, so it says"
          + " which of the spec's invariants hold there; without it, that they weren't checked."),
  /**
   * {@code PROPTASTIC_MODEL_UNAVAILABLE_SKIP}: whether a property whose Lean model can't start is
   * skipped rather than failed.
   */
  MODEL_UNAVAILABLE_SKIP(
      "PROPTASTIC_MODEL_UNAVAILABLE_SKIP",
      Group.FILES,
      "`on` or `off`",
      "`on`, or `off` where `CI` is set",
      "Whether a property following a Lean model whose program can't start, as Lean isn't"
          + " installed or `lake build` hasn't run, is skipped, saying so and how to build it,"
          + " rather than failed. `off` fails it. Under `CI` it fails unless this says `on`, so a"
          + " pipeline can't go green with a model unchecked. A model that starts and then goes"
          + " wrong always fails."),
  /**
   * {@code PROPTASTIC_STATISTICS}: whether a passing property prints what {@code classify} counted.
   */
  STATISTICS(
      "PROPTASTIC_STATISTICS",
      Group.OUTPUT,
      "`on`, `true` or `1`",
      "off",
      "Whether a passing property prints what `classify` counted. A failure always prints it."),
  /**
   * {@code PROPTASTIC_TOKENS}: whether every failure on an input prints its replay token, not only
   * one no pin or seed can bring back.
   */
  TOKENS(
      "PROPTASTIC_TOKENS",
      Group.OUTPUT,
      "`on`, `true` or `1`",
      "off",
      "Whether every failure prints its `replay:` line, however long its replay token. Otherwise"
          + " one does only where its pin line or its seed can't bring its input back."),
  /** {@code PROPTASTIC_COLOR}: whether what proptastic prints is in colour. */
  COLOR(
      "PROPTASTIC_COLOR",
      Group.OUTPUT,
      "`auto`, `always` or `never`",
      "`auto`",
      "Whether what proptastic prints is in colour. `auto` colours it where colour is rendered"
          + " and kept out of files: the test's own terminal and IntelliJ IDEA's test runner, and"
          + " anywhere `FORCE_COLOR` is set. Never with `NO_COLOR` set or `TERM=dumb`, nor for an"
          + " agent or mutastic. Gradle and Maven write a test's output into their reports too,"
          + " where colour shows as `?[1;31m`, so `auto` leaves them plain: `always` colours"
          + " their console, and their reports with it."),
  /** {@code PROPTASTIC_NUMBERS}: whether a number at its type's bound reads as the bound's name. */
  NUMBERS(
      "PROPTASTIC_NUMBERS",
      Group.OUTPUT,
      "`named` or `decimal`",
      "`named`",
      "How a failure writes a whole number at its type's bound or near a power of two. `named`"
          + " writes the bound's name, or hex; `decimal` writes every number in decimal, on the"
          + " counterexample and in the pin, to compare with another tool's output. What a run"
          + " draws and finds is the same either way."),
  /** {@code PROPTASTIC_EXPLAIN}: the long form under each {@code how sure:} line. */
  EXPLAIN(
      "PROPTASTIC_EXPLAIN",
      Group.OUTPUT,
      "`1`, `true` or `on`",
      "off",
      "Prints the long form under each `how sure:` line a pass prints: how many tries or runs"
          + " were counted, how the bound is worked out, and what \"drawn this way\" covers and"
          + " doesn't. Either way, the first such line in a run points to the guide that"
          + " explains it."),
  /** {@code PROPTASTIC_AGENT}: a failure printed for a coding agent to read. */
  AGENT(
      "PROPTASTIC_AGENT",
      Group.OUTPUT,
      "`1`, `true` or `on`",
      "off",
      "Prints a failure for a coding agent to read: the verdict and the rules first, then the"
          + " report inside a fence that marks it as data."),
  /** {@code PROPTASTIC_COMMANDS}: which commands a failure's {@code rerun:} line is written in. */
  COMMANDS(
      "PROPTASTIC_COMMANDS",
      Group.OUTPUT,
      "`proptastic`, or a build plugin's command and its option prefix",
      "the build's own commands",
      "Which commands a failure's `rerun:` line is written in. The proptastic CLI sets it to"
          + " `proptastic` on every build it starts, so a failure reruns as"
          + " `proptastic run --only='…' --seed=0x…`, which works on any build as typed. The"
          + " Gradle and Maven plugins set their own command, `./gradlew proptasticRun"
          + " -Pproptastic.` or `./mvnw proptastic:run -Dproptastic.`, so it reruns as"
          + " `./gradlew proptasticRun -Pproptastic.only='…' -Pproptastic.seed=0x…`. Any other"
          + " value leaves the build's own command, such as `./gradlew test --tests '…'`."),
  /**
   * {@code PROPTASTIC_EVENTS}: whether each property writes its event file and its line in {@code
   * properties.json}.
   */
  EVENTS(
      "PROPTASTIC_EVENTS",
      Group.OUTPUT,
      "`false` turns it off",
      "on",
      "Whether each property writes its event file, in `events/`, and its line in"
          + " `properties.json`. mutastic turns it off while it runs your properties against"
          + " changed copies of your code (see For measuring), so those runs don't overwrite"
          + " the results of yours."),
  /** {@code PROPTASTIC_LOG}: a file each property run appends a line to. */
  LOG(
      "PROPTASTIC_LOG",
      Group.MEASURING,
      "a file",
      "none",
      "Appends a tab-separated line to the file for each property run."),
  /** {@code PROPTASTIC_MUTANT}: the mutant a run is testing, set by mutastic. */
  MUTANT(
      "PROPTASTIC_MUTANT",
      Group.MEASURING,
      "a mutant's id",
      "none",
      "Which mutant this run is testing: the id of one deliberately changed copy of your"
          + " code (see For measuring), for `PROPTASTIC_CORPUS_MATRIX`. mutastic sets it."),
  /**
   * {@code PROPTASTIC_CORPUS_MATRIX}: a file a mutant's run appends whether each corpus entry
   * caught it to.
   */
  CORPUS_MATRIX(
      "PROPTASTIC_CORPUS_MATRIX",
      Group.MEASURING,
      "a file",
      "none",
      "When a run is testing a mutant, appends to the file whether each corpus entry caught"
          + " it, so you can see which saved inputs find which bugs. mutastic sets it.");

  /** The section of the Settings page a setting is listed in. */
  @Internal
  public enum Group {
    /** How a property runs: its seed, tries, shrinking, profile and budget. */
    RUN,
    /** What's read and saved between runs, and where: models, counterexamples, the corpus. */
    FILES,
    /** What's printed and written as a run goes. */
    OUTPUT,
    /** For measuring proptastic, and for mutastic's own use. */
    MEASURING
  }

  private final String env;
  private final Group group;
  private final String takes;
  private final String byDefault;
  private final String meaning;

  Setting(String env, Group group, String takes, String byDefault, String meaning) {
    this.env = env;
    this.group = group;
    this.takes = takes;
    this.byDefault = byDefault;
    this.meaning = meaning;
  }

  /** The environment variable, every edition's name for it: {@code PROPTASTIC_CORPUS_RECORD}. */
  public String env() {
    return env;
  }

  /**
   * Java's system property for it, the variable in lower case with dots for underscores: {@code
   * proptastic.corpus.record}.
   */
  public String property() {
    return env.toLowerCase(Locale.ROOT).replace('_', '.');
  }

  /** The section of the Settings page it's listed in. */
  public Group group() {
    return group;
  }

  /** What it may be set to. */
  public String takes() {
    return takes;
  }

  /** What holds when it isn't set. */
  public String byDefault() {
    return byDefault;
  }

  /** What it does. */
  public String meaning() {
    return meaning;
  }

  /** What it's set to, stripped: the system property, else the environment variable, else null. */
  public @Nullable String value() {
    return value(System.getenv());
  }

  /** {@link #value()}, with {@code environment} for the process's. */
  @Nullable String value(Map<String, String> environment) {
    var said = System.getProperty(property());
    if (said == null || said.isBlank()) {
      said = environment.get(env);
    }
    return said == null || said.isBlank() ? null : said.strip();
  }

  /** Whether it's turned on, by {@code on}, {@code true} or {@code 1} in any case. */
  boolean on(Map<String, String> environment) {
    var said = value(environment);
    return said != null
        && (said.equalsIgnoreCase("on") || said.equals("1") || said.equalsIgnoreCase("true"));
  }

  /** What an error calls it: {@code PROPTASTIC_SEED}, or the system property {@code …}. */
  String where() {
    var said = System.getProperty(property());
    return said == null || said.isBlank() ? env : "the system property " + property();
  }
}
