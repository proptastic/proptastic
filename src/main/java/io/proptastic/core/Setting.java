package io.proptastic.core;

import java.util.Locale;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Every setting proptastic reads from outside the code, declared once: the library reads each
 * through {@link #value()}, and the docs' Settings page is generated from this table, so the two
 * can't disagree.
 *
 * <p>Each setting is a system property, {@code proptastic.seed}, and an environment variable named
 * from it, {@code PROPTASTIC_SEED}. The system property wins; a blank one counts as unset. Each
 * setting's text is Markdown, for the page.
 */
public enum Setting {
  SEED(
      "proptastic.seed",
      Group.RUN,
      "`0x` and up to 16 hex digits, as a failure prints it",
      "a new seed each run",
      "The seed every random try is drawn from, so a run can be repeated. A bare number such as"
          + " `12345` is refused, with the hex form to use. A property's own `.seed(…)` wins over"
          + " it."),
  TRIES(
      "proptastic.tries",
      Group.RUN,
      "a whole number",
      "the property's `.tries(…)`, else " + Settings.TRIES_BY_DEFAULT,
      "How many tries each property makes. It wins over every property's `.tries(…)`, and over"
          + " what the profile would make."),
  SHRINK(
      "proptastic.shrink",
      Group.RUN,
      "`false` turns it off",
      "on",
      "Whether a failure is shrunk. Off, the first failing input is reported as it was found,"
          + " under `counterexample:`."),
  PROFILE(
      "proptastic.profile",
      Group.RUN,
      "`local`, `pr` or `nightly`",
      "`local`",
      "How much a run spends. `local` makes each property's tries. `pr` runs every corpus entry,"
          + " then "
          + Settings.PR_TRIES
          + " random tries, whatever the property says. `nightly` makes "
          + Settings.NIGHTLY_FACTOR
          + " times each property's tries, and adds each failure to the corpus."),
  BUDGET(
      "proptastic.budget",
      Group.RUN,
      "a duration: `500ms`, `2s`, `1m`, `1h`, or ISO-8601's `PT2S`",
      "none",
      "The most time a property may spend trying. When it runs out, the property passes, and"
          + " prints how many tries it made."),
  REPLAY(
      "proptastic.replay",
      Group.FILES,
      "`false` turns it off",
      "on",
      "Whether the failure a property's last run saved is tried first. Off, failures are neither"
          + " replayed nor saved."),
  DIR(
      "proptastic.dir",
      Group.FILES,
      "a directory",
      "`build/proptastic`, or `target/proptastic` in a Maven project",
      "Where saved failures, events and the run's `properties.json` go."),
  CORPUS(
      "proptastic.corpus",
      Group.FILES,
      "a directory, or `off`",
      "`.proptastic/corpus`",
      "The corpus: inputs kept from past failures, which run before the random tries. `off`"
          + " runs none."),
  CORPUS_RECORD(
      "proptastic.corpus.record",
      Group.FILES,
      "`true` or `false`",
      "`true` in the `nightly` profile, else `false`",
      "Whether each failing input is added to the corpus."),
  MODELS(
      "proptastic.models",
      Group.FILES,
      "a directory",
      "`models`",
      "Where a model named without a path is found: `spec(\"Reserve\", …)` reads the graph"
          + " `tla/Reserve.dot` under it, and `lean(\"Trading\")` runs the program Lake built in"
          + " `lean`, named `trading`."),
  STATISTICS(
      "proptastic.statistics",
      Group.OUTPUT,
      "`on`, `true` or `1`",
      "off",
      "Whether a passing property prints what `classify` counted. A failure always prints it."),
  COLOR(
      "proptastic.color",
      Group.OUTPUT,
      "`auto`, `always` or `never`",
      "`auto`",
      "Whether what proptastic prints is in colour. `auto` colours it where colour is rendered"
          + " and kept out of files: the test's own terminal and IntelliJ IDEA's test runner, and"
          + " anywhere `FORCE_COLOR` is set. Never with `NO_COLOR` set or `TERM=dumb`, nor for an"
          + " agent or mutastic. Gradle and Maven write a test's output into their reports too,"
          + " where colour shows as `?[1;31m`, so `auto` leaves them plain: `always` colours"
          + " their console, and their reports with it."),
  AGENT(
      "proptastic.agent",
      Group.OUTPUT,
      "`1`, `true` or `on`",
      "off",
      "Prints a failure for a coding agent to read: the verdict and the rules first, then the"
          + " report inside a fence that marks it as data."),
  EVENTS(
      "proptastic.events",
      Group.OUTPUT,
      "`false` turns it off",
      "on",
      "Whether each property writes its event file, `events/<property>.json`, and its line in"
          + " `properties.json`. mutastic turns it off while it runs your properties against"
          + " changed copies of your code (see For measuring), so those runs don't overwrite"
          + " the results of yours."),
  LOG(
      "proptastic.log",
      Group.MEASURING,
      "a file",
      "none",
      "Appends a tab-separated line to the file for each property run."),
  MUTANT(
      "proptastic.mutant",
      Group.MEASURING,
      "a mutant's id",
      "none",
      "Which mutant this run is testing: the id of one deliberately changed copy of your"
          + " code (see For measuring), for `proptastic.corpus.matrix`. mutastic sets it."),
  CORPUS_MATRIX(
      "proptastic.corpus.matrix",
      Group.MEASURING,
      "a file",
      "none",
      "When a run is testing a mutant, appends to the file whether each corpus entry caught"
          + " it, so you can see which saved inputs find which bugs. mutastic sets it.");

  /** The section of the Settings page a setting is listed in. */
  public enum Group {
    /** How a property runs: its seed, tries, shrinking, profile and budget. */
    RUN,
    /** What's read and saved between runs, and where: models, failures, the corpus. */
    FILES,
    /** What's printed and written as a run goes. */
    OUTPUT,
    /** For measuring proptastic, and for mutastic's own use. */
    MEASURING
  }

  private final String property;
  private final Group group;
  private final String takes;
  private final String byDefault;
  private final String meaning;

  Setting(String property, Group group, String takes, String byDefault, String meaning) {
    this.property = property;
    this.group = group;
    this.takes = takes;
    this.byDefault = byDefault;
    this.meaning = meaning;
  }

  /** The system property: {@code proptastic.corpus.record}. */
  public String property() {
    return property;
  }

  /** The environment variable, the property in capitals with underscores for dots. */
  public String env() {
    return property.toUpperCase(Locale.ROOT).replace('.', '_');
  }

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
    var said = System.getProperty(property);
    if (said == null || said.isBlank()) {
      said = environment.get(env());
    }
    return said == null || said.isBlank() ? null : said.strip();
  }

  /** What an error calls it: {@code PROPTASTIC_SEED}, or the system property {@code …}. */
  String where() {
    var said = System.getProperty(property);
    return said == null || said.isBlank() ? env() : "the system property " + property;
  }
}
