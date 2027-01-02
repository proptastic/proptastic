package io.proptastic.commands;

import io.proptastic.commands.Checkup.Check;
import io.proptastic.commands.Checkup.Fix;
import io.proptastic.commands.Checkup.Found;
import io.proptastic.commands.Checkup.Measured;
import io.proptastic.core.Plain;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.regex.Pattern;

/**
 * {@code doctor}: what's wrong with how a project uses proptastic, and what its last run says of
 * its properties, each with what fixes it. It reads files: it builds nothing, runs no test and
 * writes nothing. Where no run is on record, the checks that need one wait, and say so.
 *
 * @param said how the answer is written
 * @param setup what the build gives the tests
 * @param cwd where the command was typed
 * @param clock today, to say how long ago the run was
 */
public record Doctor(Run.Said said, Setup setup, Path cwd, Clock clock) {
  /**
   * What the build gives the tests.
   *
   * @param environment the {@code PROPTASTIC_*} variables of the build's own environment
   * @param settings the settings the build file gives, by their variables, which win over them
   * @param place where the build file gives them: {@code the proptastic block}
   * @param runs the names of the classes the build runs, when it goes by their names
   */
  public record Setup(
      Map<String, String> environment,
      Map<String, String> settings,
      String place,
      Optional<Pattern> runs) {
    Map<String, String> all() {
      var all = new HashMap<>(environment);
      all.putAll(settings);
      return all;
    }
  }

  /** The fewest tries a property makes unless it or a setting says. */
  private static final int TRIES_BY_DEFAULT = 100;

  /** The least a slow property takes, in milliseconds. */
  private static final long SLOW_PROPERTY = 1_000;

  /** The least every property takes for the slow ones to matter, in milliseconds. */
  private static final long SLOW_RUN = 10_000;

  /** The docs' page on a build that ran no properties. */
  private static final String NO_PROPERTIES_RAN =
      "help/troubleshooting/#the-build-ran-no-properties";

  /** The names of the classes Failsafe runs. */
  private static final Pattern INTEGRATION = Pattern.compile("IT.*|.*IT|.*ITCase");

  /** A file's name and line in an error: {@code line 3: the proposal has no id}. */
  private static final Pattern PLACED =
      Pattern.compile("(?s)line (?<line>[0-9]{1,9}): (?<said>.*)");

  /** What's read of the project, for the checks to go by. */
  private record Read(
      List<Module> modules, List<Module.Known> known, List<Event> events, List<Calls> calls) {
    static Read of(List<Module> modules, Path project) {
      var known = Module.known(modules);
      var events = new ArrayList<Event>();
      for (var each : known) {
        Event.read(each.module().files(), each.property().id()).ifPresent(events::add);
      }
      var causes = Causes.of(project);
      var calls =
          modules.stream().flatMap(module -> Calls.in(module.dir(), causes).stream()).toList();
      return new Read(modules, known, events, calls);
    }

    /** When the last property started. */
    OptionalLong ranAt() {
      return events.stream()
          .flatMap(event -> event.stamp().flatMap(Event.Stamp::startedAt).stream())
          .mapToLong(Long::longValue)
          .max();
    }

    /** The test files with properties that no run on record had. */
    List<Calls> unrun() {
      return calls.stream()
          .filter(file -> known.stream().noneMatch(each -> in(each, file)))
          .toList();
    }

    private static boolean in(Module.Known each, Calls file) {
      var property = each.property();
      return property.at().filter(at -> at.path().equals(file.path())).isPresent()
          || property.className().equals(file.className())
          || property.className().startsWith(file.className() + "$");
    }
  }

  /** What's found in {@code modules}, whose proposals are in {@code project}. */
  public Run.Answer answer(List<Module> modules, Path project) {
    var checkup = checkup(modules, project);
    var text = new CheckupText(checkup, said, clock);
    return new Run.Answer(text.rendered(), "", checkup.passes() ? 0 : 1);
  }

  /** Every check, each once. */
  Checkup checkup(List<Module> modules, Path project) {
    var read = Read.of(modules, project);
    var found = new ArrayList<Found>();
    settings().ifPresent(found::add);
    proposals(project).ifPresent(found::add);
    code(read).ifPresent(found::add);
    seeds(read).ifPresent(found::add);
    tries().ifPresent(found::add);
    discards(read).ifPresent(found::add);
    slow(read).ifPresent(found::add);
    var orphans = orphans(read);
    boolean unsure = !read.known().isEmpty() && !orphans.isEmpty() && !read.unrun().isEmpty();
    if (!unsure) {
      corpus(read, orphans).ifPresent(found::add);
    }
    found.sort(Comparator.comparing(each -> each.check));
    return new Checkup(found, waiting(read, found, unsure), read.ranAt());
  }

  /**
   * The checks that go by a run, when none is on record; and the corpus's while some properties
   * haven't run, as a saved input may be theirs.
   */
  private static List<Check> waiting(Read read, List<Found> found, boolean unsure) {
    var waiting = new LinkedHashSet<Check>();
    if (read.known().isEmpty()) {
      waiting.addAll(List.of(Check.NOT_RUN, Check.FIXED_SEED));
    }
    if (read.events().isEmpty()) {
      waiting.addAll(List.of(Check.MANY_DISCARDS, Check.SLOW_PROPERTIES));
    }
    if (read.known().isEmpty() || unsure) {
      waiting.add(Check.CORPUS_UNUSED);
    }
    found.forEach(each -> waiting.remove(each.check));
    return List.copyOf(waiting);
  }

  /** The settings no property can read: one finding, the first its headline. */
  private Optional<Found> settings() {
    var wrong = SettingValues.in(setup.all());
    if (wrong.isEmpty()) {
      return Optional.empty();
    }
    var first = wrong.get(0);
    var finding =
        new Found(Check.SETTINGS_UNREADABLE, first.said() + ", so " + first.so())
            .fixedBy(
                setup.settings().containsKey(first.variable())
                    ? Fix.edit("change " + built(first.variable()) + ", such as " + first.example())
                    : Fix.run("export " + first.variable() + "=" + first.example(), ""));
    wrong.stream().skip(1).forEach(each -> finding.detail.add(each.said()));
    return Optional.of(finding);
  }

  /** {@code tries in the proptastic block}: a setting as the build file gives it. */
  private String built(String variable) {
    var name = variable.substring("PROPTASTIC_".length()).replace('_', '-');
    return Options.camel(name.toLowerCase(java.util.Locale.ROOT)) + " in " + setup.place();
  }

  /** What takes {@code variable} away, and {@code why}. */
  private Fix without(String variable, String why) {
    return setup.settings().containsKey(variable)
        ? Fix.edit("take out " + built(variable) + "; " + why)
        : Fix.run("unset " + variable, why);
  }

  /** The proposed examples: that they don't read, or that they wait. */
  private Optional<Found> proposals(Path project) {
    var file = project.resolve(Proposals.FILE);
    try {
      return proposed(Proposals.read(project).size())
          .map(each -> each.at(Reports.shown(file, cwd)));
    } catch (Failure failure) {
      var says = Proposals.FILE + " doesn't read, so no proposed example can be accepted";
      var finding = new Found(Check.PROPOSALS_UNREADABLE, says).at(Reports.shown(file, cwd));
      var message = failure.said().replace("couldn't read " + file + ": ", "");
      var placed = PLACED.matcher(message);
      boolean known = placed.matches();
      finding.line =
          known ? OptionalLong.of(Long.parseLong(placed.group("line"))) : OptionalLong.empty();
      finding.detail.add(known ? placed.group("said") : message);
      return Optional.of(finding);
    }
  }

  /** {@code count} proposed examples, which a person accepts or removes. */
  private Optional<Found> proposed(int count) {
    if (count == 0) {
      return Optional.empty();
    }
    var waits = count == 1 ? " waits for a person" : " wait for a person";
    var these = count == 1 ? "it" : "them";
    return Optional.of(
        new Found(
                Check.PROPOSALS_WAITING,
                Text.counted(count, "proposed example", "proposed examples") + waits)
            .fixedBy(
                new Fix(
                    said.spelling().command("example"),
                    "to read " + these + ", then accept or remove",
                    true)));
  }

  /** Whether the tests have properties, and a run has had them. */
  private Optional<Found> code(Read read) {
    if (!read.known().isEmpty()) {
      var unrun = read.unrun();
      return unrun.isEmpty() ? Optional.empty() : Optional.of(notRun(unrun));
    }
    if (read.calls().isEmpty()) {
      return Optional.of(
          new Found(Check.NO_PROPERTIES, "No test here has a property yet")
              .fixedBy(
                  Fix.edit(
                      "start with a round trip or a comparison with simpler code: both suit most"
                          + " projects"))
              .reading("patterns/"));
    }
    return Optional.of(noRun(read.calls()));
  }

  /**
   * That no run of {@code calls} is on record. A run that had none leaves no record, so where
   * something keeps every file out, another would say no more.
   */
  private Found noRun(List<Calls> calls) {
    var files = Text.counted(calls.size(), "test file", "test files");
    var finding =
        new Found(
                Check.NO_RUN,
                "There are properties in " + files + ", and no run of them on record here")
            .reading(NO_PROPERTIES_RAN);
    boolean every = calls.stream().allMatch(this::keptOut);
    var kept = every ? keptOut(calls, false) : Optional.<Causes.Cause>empty();
    if (kept.isEmpty()) {
      var why = "if one has passed already, the page has the likely causes";
      return finding.fixedBy(Fix.run(said.spelling().command("run"), why));
    }
    if (calls.size() > 1) {
      calls.forEach(file -> finding.files.add(file.file().getFileName().toString()));
    }
    finding.detail.add(kept.get().detail());
    return finding.fixedBy(kept.get().fix());
  }

  /** Whether something is known to keep {@code file} out of a run. */
  private boolean keptOut(Calls file) {
    return file.keptOut().isPresent() || !file.ends() || misnamed(file);
  }

  /** Whether the build runs classes by their names, and not this one. */
  private boolean misnamed(Calls file) {
    return setup.runs().filter(runs -> !named(runs, file)).isPresent();
  }

  /**
   * What keeps some of {@code unrun} out of a run, the likeliest first, and what lets them in.
   *
   * @param ran whether a run has had others, so the build finds the kind of test they are
   */
  private Optional<Causes.Cause> keptOut(List<Calls> unrun, boolean ran) {
    var misnamed = unrun.stream().filter(this::misnamed).toList();
    if (!misnamed.isEmpty()) {
      return Optional.of(
          new Causes.Cause(
              "Maven runs only classes named Test…, …Test, …Tests or …TestCase.",
              renamed(misnamed, misnamed.size() == unrun.size())));
    }
    var caused =
        unrun.stream()
            .flatMap(file -> file.keptOut().stream())
            .filter(cause -> !(ran && cause.finds()))
            .findFirst();
    if (caused.isPresent() || unrun.stream().anyMatch(Calls::ends)) {
      return caused;
    }
    return Optional.of(
        new Causes.Cause(
            "forAll tries nothing until .check(…) ends its chain.",
            "end each forAll with .check(…)"));
  }

  /** The test files no run had, and the likely cause: their names, their chains, or no full run. */
  private Found notRun(List<Calls> unrun) {
    var files = Text.counted(unrun.size(), "test file has", "test files have");
    var finding =
        new Found(Check.NOT_RUN, files + " properties that no run on record had")
            .reading(NO_PROPERTIES_RAN);
    unrun.forEach(file -> finding.files.add(file.file().getFileName().toString()));
    var kept = keptOut(unrun, true);
    if (kept.isPresent()) {
      finding.detail.add(kept.get().detail());
      return finding.fixedBy(kept.get().fix());
    }
    var sets = unrun.stream().map(Calls::set).distinct().toList();
    boolean integration =
        unrun.stream().anyMatch(file -> INTEGRATION.matcher(file.simpleName()).matches());
    return finding.fixedBy(
        Fix.run(said.spelling().tests(sets, integration), "to run every test once"));
  }

  /** To give {@code misnamed} a name Maven runs, or to tell it theirs. */
  private static String renamed(List<Calls> misnamed, boolean every) {
    var one = misnamed.size() == 1;
    var these = one ? "it" : "them";
    var which =
        every ? these : one ? misnamed.get(0).file().getFileName().toString() : "those that aren't";
    return "rename " + which + ", or list " + these + " in the <includes> of maven-surefire-plugin";
  }

  private static boolean named(Pattern runs, Calls file) {
    return runs.matcher(file.simpleName()).matches();
  }

  /** A seed every run starts from: the setting's, else those in the code. */
  private Optional<Found> seeds(Read read) {
    if (!setup.all().getOrDefault("PROPTASTIC_SEED", "").isBlank()) {
      return Optional.of(
          new Found(
                  Check.FIXED_SEED,
                  "Every property tries the same inputs every run, as PROPTASTIC_SEED is set")
              .fixedBy(without("PROPTASTIC_SEED", "a failure prints the seed to run it again with"))
              .reading("concepts/seeds-and-replay/"));
    }
    return seededInCode(read);
  }

  private static Optional<Found> seededInCode(Read read) {
    var seeded =
        read.known().stream()
            .filter(each -> each.property().seeded().equals("chain"))
            .map(each -> Measured.named(Module.header(each.property())))
            .toList();
    if (seeded.isEmpty()) {
      return Optional.empty();
    }
    var says =
        seeded.size() == 1
            ? "1 property tries the same inputs every run, as .seed(…) is in its code"
            : Text.thousands(seeded.size())
                + " properties try the same inputs every run, as .seed(…) is in their code";
    var finding = new Found(Check.FIXED_SEED, says);
    finding.properties.addAll(seeded);
    return Optional.of(
        finding
            .fixedBy(
                Fix.edit("take .seed(…) out, and pin the one input that matters with .example(…)"))
            .reading("concepts/seeds-and-replay/"));
  }

  /** Tries set from outside to fewer than the default, over whatever the code asks for. */
  private Optional<Found> tries() {
    var tries = setup.all().getOrDefault("PROPTASTIC_TRIES", "").strip();
    if (!tries.matches("[0-9]{1,9}") || Integer.parseInt(tries) >= TRIES_BY_DEFAULT) {
      return Optional.empty();
    }
    int count = Integer.parseInt(tries);
    var makes = count == 0 ? "no new tries" : Text.counted(count, "try", "tries");
    return Optional.of(
        new Found(
                Check.FEW_TRIES,
                "PROPTASTIC_TRIES is "
                    + count
                    + ", so every property makes "
                    + makes
                    + ", whatever its code asks for")
            .fixedBy(
                without(
                    "PROPTASTIC_TRIES",
                    "where time is short, PROPTASTIC_BUDGET=2s limits only slow properties")));
  }

  /** The properties that threw away half or more of what they drew, the most first. */
  private static Optional<Found> discards(Read read) {
    var wasteful =
        read.events().stream()
            .flatMap(event -> drawn(event).stream())
            .filter(each -> each.discarded().orElse(0) > 0)
            .filter(each -> each.discarded().orElse(0) >= each.tries().orElse(0))
            .sorted(
                Comparator.comparingInt((Measured each) -> -thrownAway(each))
                    .thenComparing(Measured::property))
            .toList();
    if (wasteful.isEmpty()) {
      return Optional.empty();
    }
    var says =
        wasteful.size() == 1
            ? "1 property throws away half or more of what it draws"
            : Text.thousands(wasteful.size())
                + " properties throw away half or more of what they draw";
    var finding = new Found(Check.MANY_DISCARDS, says);
    finding.properties.addAll(wasteful);
    return Optional.of(
        finding
            .fixedBy(Fix.edit("draw only what the check can use, in place of assume or filter"))
            .reading("concepts/health-checks/#filter"));
  }

  /** What a pass drew, or a property that ended with no counterexample. */
  private static Optional<Measured> drawn(Event event) {
    if (event instanceof Event.Passed passed) {
      return Optional.of(
          Measured.drawn(passed.fixed().property(), passed.tries(), passed.discarded()));
    }
    if (event instanceof Event.Inconclusive ended) {
      return Optional.of(
          Measured.drawn(ended.fixed().property(), ended.tries(), ended.discarded()));
    }
    return Optional.empty();
  }

  /** The percent of what it drew that it threw away, to the nearest. */
  static int thrownAway(Measured measured) {
    long discarded = measured.discarded().orElse(0);
    long all = measured.tries().orElse(0) + discarded;
    return (int) ((discarded * 100 + all / 2) / Math.max(1, all));
  }

  /**
   * The few properties that take most of the time: each takes a second and ten times what the
   * middle one does, and between them they take half the time, of ten seconds or more in all.
   */
  private Optional<Found> slow(Read read) {
    var timed =
        read.events().stream()
            .flatMap(event -> took(event).stream())
            .sorted(
                Comparator.comparingLong((Measured each) -> -each.durationMs().orElse(0))
                    .thenComparing(Measured::property))
            .toList();
    if (timed.isEmpty()) {
      return Optional.empty();
    }
    // of an even number, the faster of the two in the middle
    long middle = timed.get(timed.size() / 2).durationMs().orElse(0);
    long least = Math.max(SLOW_PROPERTY, middle * 10);
    var slowest = timed.stream().filter(each -> each.durationMs().orElse(0) >= least).toList();
    long all = total(timed);
    return all < SLOW_RUN || total(slowest) * 2 < all
        ? Optional.empty()
        : Optional.of(slowest(slowest, timed.size(), all));
  }

  /** The {@code slowest} of {@code count} properties, which took {@code all} between them. */
  private Found slowest(List<Measured> slowest, int count, long all) {
    long slow = total(slowest);
    var says =
        Plain.format(
            "%d of %d properties take%s %d%% of the time, %s of %s",
            slowest.size(),
            count,
            slowest.size() == 1 ? "s" : "",
            slow * 100 / all,
            CheckupText.duration(slow),
            CheckupText.duration(all));
    var finding = new Found(Check.SLOW_PROPERTIES, says);
    finding.properties.addAll(slowest);
    finding.took = all;
    return finding.fixedBy(
        Fix.run(
            "PROPTASTIC_BUDGET=2s " + said.spelling().command("run", "--profile=pr"),
            "on pull requests; the nightly profile with no budget each night"));
  }

  private static long total(List<Measured> timed) {
    return timed.stream().mapToLong(each -> each.durationMs().orElse(0)).sum();
  }

  private static Optional<Measured> took(Event event) {
    if (event instanceof Event.Passed passed) {
      return Optional.of(Measured.took(passed.fixed().property(), passed.durationMs()));
    }
    if (event instanceof Event.Failed failed) {
      return failed.durationMs().map(took -> Measured.took(failed.fixed().property(), took));
    }
    if (event instanceof Event.Inconclusive ended) {
      return Optional.of(Measured.took(ended.fixed().property(), ended.durationMs()));
    }
    return Optional.empty();
  }

  /** The directories of saved inputs no property uses. */
  private List<CorpusFiles.Kept> orphans(Read read) {
    var corpus = new Corpus(Options.of(Map.of()), List.of("corpus"), said, setup.all(), cwd);
    return corpus.plan(read.modules()).held.orphans;
  }

  private Optional<Found> corpus(Read read, List<CorpusFiles.Kept> orphans) {
    if (read.known().isEmpty() || orphans.isEmpty()) {
      return Optional.empty();
    }
    var counted = Text.counted(orphans.size(), "folder", "folders");
    var root = Optional.ofNullable(orphans.get(0).dir().getParent()).orElse(cwd);
    var finding =
        new Found(
                Check.CORPUS_UNUSED,
                counted
                    + " of saved inputs belong"
                    + (orphans.size() == 1 ? "s" : "")
                    + " to no property")
            .at(Reports.shown(root, cwd));
    finding.detail.add("A renamed test leaves its old folder. .id(…) on a property keeps it.");
    return Optional.of(
        finding.fixedBy(Fix.run(said.spelling().command("corpus", "--prune"), "to drop them")));
  }
}
