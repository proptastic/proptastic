package io.proptastic.commands;

import io.proptastic.core.HowSure;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * {@code explain}: what proptastic knows of a property from its last run, in mutastic's shape, as
 * proptastic-rs's {@code explain.rs} says it: a headline with the file and line, the facts aligned
 * on their colons, then About. Its {@code how sure} fact is the run line's in full, worked from the
 * numbers the event holds; with an outcome, where the outcome sits in the model, its share of the
 * last run and the smallest input that reached it. Bare, every property the manifests have, a line
 * each.
 *
 * <p>It reads the manifest, the events, a saved counterexample, the proposals and the corpus. A
 * property with no last run runs once first, which the plugin does as its build ({@link
 * Plan#unrun}). It explains, it doesn't judge: it exits 0 whatever it finds.
 *
 * @param asked what was asked: {@code property}, {@code outcome}, {@code at} and the format
 * @param args the line as typed, the CLI's words, the command first
 * @param said how the answer is written
 */
public record Explain(
    Options asked, List<String> args, Run.Said said, Map<String, String> environment) {
  /** Explain with no {@code PROPTASTIC_*} variables: the corpus where it is by default. */
  public Explain(Options asked, List<String> args, Run.Said said) {
    this(asked, args, said, Map.of());
  }

  /**
   * What {@code explain} answers of: the properties the manifests have, and those chosen; none
   * chosen lists them all.
   */
  public record Plan(List<Module.Known> known, List<Module.Known> chosen) {
    /** Whether it lists every property, as nothing was named. */
    public boolean listing() {
      return chosen.isEmpty();
    }

    /** The properties chosen that have no last run, so run once before the answer. */
    public List<Module.Known> unrun() {
      return chosen.stream()
          .filter(each -> Event.read(each.module().files(), each.property().id()).isEmpty())
          .toList();
    }
  }

  /** The plan the words and options make of the properties {@code modules}' manifests have. */
  public Plan plan(List<Module> modules) {
    var known = Module.known(modules);
    var named = asked.value("property").map(List::of).orElse(List.of());
    var at = asked.values("at");
    if (named.isEmpty() && at.isEmpty()) {
      return new Plan(known, List.of());
    }
    return new Plan(known, new Select(known, args, said.spelling()).chosen(named, at));
  }

  /** What's said on stderr as {@code known}, which has no last run, runs once: {@code ran}. */
  public static String runsOnce(Module.Known known, String ran) {
    return "proptastic: there's no last run of "
        + Module.shown(known.property())
        + ", so it runs once: "
        + ran
        + "\n";
  }

  /** The answer, from the files the last run left in the project {@code project}. */
  public Run.Answer answer(Plan plan, Path project) {
    if (plan.listing()) {
      return answered(listed(plan.known(), project));
    }
    var out = new StringBuilder();
    boolean jsonl = said.format().equals("jsonl");
    for (int index = 0; index < plan.chosen().size(); index++) {
      var found = Found.of(plan.chosen().get(index), plan.known(), project, environment);
      if (index > 0 && !jsonl) {
        out.append('\n');
      }
      var outcome = asked.value("outcome");
      if (jsonl) {
        out.append(JsonOut.write(found.json())).append('\n');
      } else if (outcome.isPresent()) {
        out.append(outcomeCard(found, outcome.get()));
      } else {
        out.append(card(found));
      }
    }
    return answered(out.toString());
  }

  private static Run.Answer answered(String stdout) {
    return new Run.Answer(stdout, "", 0);
  }

  /** The corpus kept for a property: its entries, and how many are stale. */
  private record Kept(int entries, int stale) {}

  /**
   * What's known of one property: the manifest's record, its last event, the property that has
   * taken its place since, its saved counterexample, its proposals, its corpus and where its source
   * is.
   */
  private record Found(
      Module module,
      Manifest.Property property,
      Optional<Event> event,
      Optional<String> replacedBy,
      Optional<Counterexamples.Saved> saved,
      List<Proposals.Proposal> proposals,
      Kept kept,
      Optional<Path> source,
      Path project) {
    static Found of(
        Module.Known known, List<Module.Known> all, Path project, Map<String, String> environment) {
      var module = known.module();
      var property = known.property();
      var proposals =
          Proposals.read(project).stream()
              .filter(proposal -> proposal.property().equals(property.id()))
              .toList();
      var event = Event.read(module.files(), property.id());
      var source = property.at().flatMap(at -> Explain.source(module.dir(), at.path()));
      return new Found(
          module,
          property,
          event,
          Replaced.by(all, known, event, source).map(Module::header),
          saved(module, property),
          proposals,
          Explain.kept(module, property, environment),
          source,
          project);
    }

    private static Optional<Counterexamples.Saved> saved(
        Module module, Manifest.Property property) {
      try {
        return Counterexamples.read(module.files(), property.id());
      } catch (Failure refused) {
        // a file it refuses counts as none saved (decision 67)
        return Optional.empty();
      }
    }

    /**
     * Its last run's event: none when another property has taken its place since, as its event is
     * from before.
     */
    Optional<Event> lastRun() {
      return replacedBy.isPresent() ? Optional.empty() : event;
    }

    Optional<Event.Passed> passed() {
      return lastRun().filter(Event.Passed.class::isInstance).map(Event.Passed.class::cast);
    }

    Optional<Event.Inconclusive> inconclusive() {
      return lastRun()
          .filter(Event.Inconclusive.class::isInstance)
          .map(Event.Inconclusive.class::cast);
    }

    Optional<Event.Failed> failed() {
      return lastRun().filter(Event.Failed.class::isInstance).map(Event.Failed.class::cast);
    }

    /**
     * The property as one JSON object, for a tool, {@code proptastic.explain/v1}: who and where it
     * is, its last run's event as the library wrote it, or what has taken its place since, its
     * counterexample, its proposals and its corpus.
     */
    Object json() {
      var line =
          JsonOut.object(
              "schema",
              "proptastic.explain/v1",
              "id",
              property.id(),
              "name",
              Module.header(property),
              "displayName",
              property.displayName(),
              "at",
              atJson(),
              "source",
              source.map(file -> Reports.shown(file, project)),
              "task",
              property.task());
      line.putAll(knownJson());
      return line;
    }

    /** What's known of the property, for a tool: its last run, and what's kept of it. */
    private Map<String, @Nullable Object> knownJson() {
      return JsonOut.object(
          "event",
          lastLine(),
          "replacedBy",
          replacedBy,
          "counterexample",
          savedJson(),
          "proposals",
          proposals.stream().map(Proposals.Proposal::id).toList(),
          "corpus",
          JsonOut.object("entries", kept.entries(), "stale", kept.stale()));
    }

    private Optional<Map<String, @Nullable Object>> atJson() {
      return property.at().map(at -> JsonOut.object("path", at.path(), "line", at.line()));
    }

    private Optional<Map<String, @Nullable Object>> savedJson() {
      return saved.map(each ->
          JsonOut.object(
              "id", each.idFor(property.id()), "file", Reports.shown(each.file(), project)));
    }

    /** The last run's event as the library wrote it; none when there's none it can read. */
    private @Nullable Object lastLine() {
      if (replacedBy.isPresent()) {
        return null;
      }
      try {
        var text =
            Files.readString(Event.file(module.files(), property.id()), StandardCharsets.UTF_8);
        return Fields.read(text).map();
      } catch (IOException | IllegalArgumentException e) {
        return null;
      }
    }
  }

  /**
   * The inputs kept for {@code property} in its module's corpus, and how many its domains no longer
   * draw as they were found.
   */
  private static Kept kept(
      Module module, Manifest.Property property, Map<String, String> environment) {
    var root = Corpus.root(module, environment);
    var dir = CorpusFiles.dir(root, property.key());
    CorpusFiles.Kept read;
    try {
      read = CorpusFiles.kept(dir);
    } catch (Failure unreadable) {
      return new Kept(0, 0);
    }
    var fingerprint = CorpusFiles.fingerprint(property.domains());
    var stale =
        (int) read.entries().stream().filter(entry -> entry.staleUnder(fingerprint)).count();
    return new Kept(read.entries().size(), stale);
  }

  /**
   * The source file {@code path}, as the manifest's {@code at} names it under a source root, in
   * {@code module}: under {@code src/<set>/<language>/}, the test sets first.
   */
  public static Optional<Path> source(Path module, String path) {
    var direct = module.resolve(path);
    if (Files.isRegularFile(direct)) {
      return Optional.of(direct);
    }
    var sets = new ArrayList<>(Listing.dirs(module.resolve("src")));
    sets.sort(
        java.util.Comparator.comparing((Path set) -> set.getFileName().toString().equals("main"))
            .thenComparing(Path::compareTo));
    for (var set : sets) {
      for (var language : List.of("java", "kotlin", "groovy")) {
        var file = set.resolve(language).resolve(path);
        if (Files.isRegularFile(file)) {
          return Optional.of(file);
        }
      }
    }
    return Optional.empty();
  }

  /** Every property the manifests have, a line each: how its last run went, and where it is. */
  private String listed(List<Module.Known> known, Path project) {
    if (known.isEmpty()) {
      return "proptastic knows no property here yet: a first run registers them.\n\n "
          + Text.paint(said.color(), Text.BLUE, "Next:")
          + " "
          + said.spelling().command("run")
          + "\n";
    }
    var found = readable(known, project);
    if (said.format().equals("jsonl")) {
      var lines = new StringBuilder();
      found.forEach(each -> lines.append(JsonOut.write(each.json())).append('\n'));
      return lines.toString();
    }
    var first = Module.header(known.get(0).property());
    return table(found)
        + "\n "
        + Text.paint(said.color(), Text.BLUE, "Next:")
        + " "
        + said.spelling().command("explain", "--property=" + Text.quoted(first))
        + "\n";
  }

  /** What's known of each property in {@code known}, those whose files can be read. */
  private List<Found> readable(List<Module.Known> known, Path project) {
    var found = new ArrayList<Found>();
    for (var each : known) {
      try {
        found.add(Found.of(each, known, project, environment));
      } catch (Failure unreadable) {
        // as the CLI: a property whose files it can't read is left out of the list
      }
    }
    return found;
  }

  /** A line a property: how its last run went, its name, padded, and its summary. */
  private String table(List<Found> found) {
    var names = found.stream().map(each -> Module.shown(each.property())).toList();
    int width = names.stream().mapToInt(Explain::length).max().orElse(0);
    var lines = new StringBuilder();
    for (int index = 0; index < found.size(); index++) {
      var name = names.get(index);
      lines
          .append(' ')
          .append(verdict(found.get(index)))
          .append(' ')
          .append(name)
          .append(" ".repeat(width - length(name)))
          .append("  ")
          .append(summary(found.get(index)))
          .append('\n');
    }
    return lines.toString();
  }

  private static int length(String text) {
    return text.codePointCount(0, text.length());
  }

  /** The glyph for how a property's last run went. */
  private String verdict(Found found) {
    var event = found.lastRun().orElse(null);
    if (event instanceof Event.Passed) {
      return Text.paint(said.color(), Text.GREEN, Text.PASS);
    }
    if (event instanceof Event.Failed || event instanceof Event.Inconclusive) {
      return Text.paint(said.color(), Text.RED, Text.FAIL);
    }
    return Text.paint(said.color(), Text.AMBER, Text.OPEN);
  }

  /** A property's last run in a few words, and where its {@code forAll} is. */
  private static String summary(Found found) {
    var words = new ArrayList<String>();
    var passed = found.passed();
    var failed = found.failed();
    if (found.replacedBy().isPresent()) {
      words.add("didn't run: " + found.replacedBy().get() + " is at its line now");
    } else if (passed.isPresent()) {
      words.add(passedSaid(passed.get()));
      passed.get().model().ifPresent(model -> words.add("followed " + model.name()));
    } else if (failed.isPresent()) {
      words.add(failedSaid(failed.get()));
    } else if (found.inconclusive().isPresent()) {
      words.add(Summary.NO_COUNTEREXAMPLE);
    } else {
      words.add("no last run");
    }
    found.property().at().ifPresent(at -> words.add(at.path() + ":" + at.line()));
    return String.join(" · ", words);
  }

  private static String passedSaid(Event.Passed passed) {
    return "passed " + Text.counted(passed.tries(), "try", "tries");
  }

  private static String failedSaid(Event.Failed failed) {
    if (failed.example().isPresent()) {
      return "failed on example " + failed.example().get();
    }
    return failed.id().map(id -> "failed · counterexample " + id).orElse("failed");
  }

  /** A property's card: the headline, where its {@code forAll} is, its facts, Next, then About. */
  private String card(Found found) {
    return headline(found)
        + located(found)
        + "\n"
        + aligned(facts(found))
        + "\n"
        + next(found)
        + about(found);
  }

  /** {@code ✓ PASSED SortTest#sorts}: how its last run went, and the property. */
  private String headline(Found found) {
    var event = found.lastRun().orElse(null);
    String label;
    String code;
    if (event instanceof Event.Passed) {
      label = Text.PASS + " PASSED";
      code = Text.GREEN;
    } else if (event instanceof Event.Failed || event instanceof Event.Inconclusive) {
      label = Text.FAIL + " FAILED";
      code = Text.RED;
    } else {
      label = Text.OPEN + " NOT RUN";
      code = Text.AMBER;
    }
    return "  "
        + Text.paint(said.color(), code, label)
        + "  "
        + Text.paint(said.color(), Text.BOLD, Module.shown(found.property()))
        + "\n";
  }

  /** Where the {@code forAll} is: the file and line, and the line itself, in mutastic's gutter. */
  private String located(Found found) {
    var at = found.property().at();
    if (at.isEmpty()) {
      return "    " + Text.CORNER + " where its forAll is isn't known: the manifest has no at\n";
    }
    if (found.source().isEmpty()) {
      return "    " + Text.CORNER + " " + at.get() + "\n";
    }
    var file = found.source().get();
    var place = Reports.shown(file, found.project()) + ":" + at.get().line();
    return "    "
        + Text.CORNER
        + " "
        + Text.paint(said.color(), Text.CYAN, place)
        + "\n"
        + gutter(file, at.get().line());
  }

  /** The line {@code number} of {@code file}, in mutastic's gutter; nothing when there's none. */
  private static String gutter(Path file, long number) {
    String text;
    try {
      text = Files.readString(file, StandardCharsets.UTF_8);
    } catch (IOException e) {
      text = "";
    }
    var lines = text.lines().toList();
    if (number < 1 || number > lines.size()) {
      return "";
    }
    var blank = " " + " ".repeat(String.valueOf(number).length()) + " " + Text.GUTTER + "\n";
    var code = " " + number + " " + Text.GUTTER + " " + lines.get((int) number - 1) + "\n";
    return blank + code + blank;
  }

  /**
   * A fact: its name, and its lines; a line after the first hangs under the first's value, but the
   * long form's lines, which start with spaces, stay as the library wraps them.
   */
  private record Fact(String name, List<String> lines) {
    Fact(String name, String line) {
      this(name, List.of(line));
    }
  }

  /** The facts of a property's last run. */
  private static List<Fact> facts(Found found) {
    var facts = new ArrayList<Fact>();
    if (found.replacedBy().isPresent()) {
      facts.add(new Fact("last run", replacedSaid(found, found.replacedBy().get())));
    } else if (found.passed().isPresent()) {
      facts.addAll(passedFacts(found.passed().get()));
    } else if (found.failed().isPresent()) {
      facts.addAll(failedFacts(found.failed().get()));
    } else if (found.inconclusive().isPresent()) {
      facts.addAll(inconclusiveFacts(found.inconclusive().get()));
    } else {
      facts.add(new Fact("last run", "none: it didn't run, so nothing is known of it"));
    }
    facts.add(new Fact("counterexample", savedSaid(found)));
    facts.add(new Fact("corpus", corpusSaid(found.kept())));
    var proposed =
        found.proposals().stream().map(each -> each.id() + ": " + each.reason()).toList();
    facts.add(new Fact("proposals", proposed.isEmpty() ? List.of("none") : proposed));
    return facts;
  }

  /** The inputs kept, and how many are stale. */
  private static String corpusSaid(Kept kept) {
    if (kept.entries() == 0) {
      return "no inputs kept";
    }
    var said = inputs(kept.entries()) + " kept";
    return kept.stale() == 0 ? said : said + ", " + Text.thousands(kept.stale()) + " stale";
  }

  /** Why a property {@code other} took the place of has no last run. */
  private static List<String> replacedSaid(Found found, String other) {
    var started = found.event().flatMap(Event::stamp).map(Event.Stamp::started).orElse("");
    return List.of(
        "none since " + other + " took its line, and this test is named nowhere in its file",
        "its last event, from " + started + ", is from before");
  }

  private static String inputs(long count) {
    return Text.counted(count, "input", "inputs");
  }

  /** A pass's facts: the run, how sure it is in full, the model and its outcomes, and the cases. */
  private static List<Fact> passedFacts(Event.Passed passed) {
    var facts = new ArrayList<Fact>();
    facts.add(new Fact("last run", runSaid(passed)));
    facts.add(new Fact("started", passed.fixed().started()));
    facts.add(new Fact("how sure", howSure(passed)));
    passed.model().ifPresent(model -> facts.add(new Fact("model", modelSaid(model))));
    passed
        .outcomes()
        .ifPresent(outcomes -> facts.add(new Fact("outcomes", outcomesSaid(outcomes))));
    if (!passed.statistics().isEmpty()) {
      facts.add(new Fact("cases", casesSaid(passed)));
    }
    return facts;
  }

  /** A pass's run: its tries, discards and corpus, its seed, profile and time. */
  private static String runSaid(Event.Passed passed) {
    var run = new ArrayList<String>();
    run.add(passedSaid(passed));
    if (passed.discarded() > 0) {
      run.add(Text.thousands(passed.discarded()) + " discarded");
    }
    if (passed.corpus() > 0) {
      run.add(Text.thousands(passed.corpus()) + " from the corpus");
    }
    run.add("seed " + passed.seed());
    run.add(passed.profile() + " profile");
    run.add(Text.thousands(passed.durationMs()) + "ms");
    return String.join(" · ", run);
  }

  /** {@code Calendar.isLeap 2 (command) · proved …}. */
  private static String modelSaid(Event.Model model) {
    var said =
        model.name()
            + model.version().map(version -> " " + version).orElse("")
            + " ("
            + model.kind()
            + ")";
    return model.proved().isEmpty()
        ? said
        : said + " · proved " + String.join(", ", model.proved());
  }

  /** Each outcome's share of the run: {@code leap 21 (21%) · common 79 (79%)}. */
  private static String outcomesSaid(List<Event.Outcome> outcomes) {
    long total = outcomes.stream().mapToLong(Event.Outcome::count).sum();
    return String.join(" · ", outcomes.stream().map(each -> outcomeShare(each, total)).toList());
  }

  /** What {@code classify} counted, each label's share of the tries. */
  private static String casesSaid(Event.Passed passed) {
    var cases = new ArrayList<String>();
    passed
        .statistics()
        .forEach((label, count) ->
            cases.add(
                label + " " + Text.thousands(count) + " (" + share(count, passed.tries()) + ")"));
    return String.join(" · ", cases);
  }

  /**
   * The {@code how sure} fact: the line, then decision 41's long form, from the event's numbers.
   */
  private static List<String> howSure(Event.Passed passed) {
    var sure = passed.howSure();
    if (sure.isEmpty()) {
      return List.of("nothing was drawn at random, so a pass claims no share of inputs");
    }
    var unit =
        Arrays.stream(HowSure.Unit.values())
            .filter(each -> each.json.equals(sure.get().unit()))
            .findFirst();
    long count = sure.get().passed();
    var line =
        unit.filter(known -> count > 0 && count <= Integer.MAX_VALUE)
            .flatMap(known -> HowSure.line((int) count, known));
    if (unit.isEmpty() || line.isEmpty()) {
      return List.of(Text.thousands(count) + " " + sure.get().unit() + " passed");
    }
    var lines = new ArrayList<String>();
    lines.add(line.get().substring("  how sure: ".length()));
    lines.addAll(HowSure.explained((int) count, unit.get()));
    return lines;
  }

  /** {@code breach 36 (36%)}, or why it can't come up. */
  private static String outcomeShare(Event.Outcome outcome, long total) {
    return outcome
        .unreachable()
        .map(why -> outcome.name() + " unreachable (" + why + ")")
        .orElseGet(() ->
            outcome.name()
                + " "
                + Text.thousands(outcome.count())
                + " ("
                + share(outcome.count(), total)
                + ")");
  }

  /** {@code count} of {@code total} as a percentage, to one place below 10%: 36%, 0.4%. */
  static String share(long count, long total) {
    if (total == 0) {
      return "0%";
    }
    double percent = count * 100.0 / total;
    if (percent >= 10.0 || percent == 0.0) {
      return new BigDecimal(percent).setScale(0, RoundingMode.HALF_EVEN).toPlainString() + "%";
    }
    var one = new BigDecimal(percent).setScale(1, RoundingMode.HALF_EVEN);
    return one.stripTrailingZeros().toPlainString() + "%";
  }

  /**
   * How a failure was found: after how many tries, or by replaying its saved counterexample, which
   * runs before any try, so its event says 0.
   */
  private static String foundAfter(long tries) {
    return tries == 0
        ? "on its saved counterexample"
        : "after " + Text.counted(tries, "try", "tries");
  }

  /** A failure's facts: how it failed, the input, the pin line, the check's message, the rerun. */
  private static List<Fact> failedFacts(Event.Failed failed) {
    var run = new ArrayList<String>();
    run.add(failedSaid(failed));
    failed.tries().ifPresent(tries -> run.add(foundAfter(tries)));
    failed.seed().ifPresent(seed -> run.add("seed " + seed));
    if (failed.flaky()) {
      run.add("flaky: it passed when run again");
    }
    var facts = new ArrayList<Fact>();
    facts.add(new Fact("last run", String.join(" · ", run)));
    facts.add(new Fact("started", failed.fixed().started()));
    facts.add(new Fact("input", failed.input().lines().toList()));
    failed.pin().ifPresent(pin -> facts.add(new Fact("pin it", pin)));
    failed
        .assertion()
        .filter(said -> !said.isEmpty())
        .ifPresent(said -> facts.add(new Fact("check said", said.lines().toList())));
    failed.rerun().ifPresent(rerun -> facts.add(new Fact("rerun", rerun)));
    return facts;
  }

  /**
   * A failure's facts when no input broke the check: how it ended, its whole message, and its rerun
   * line where the message has none.
   */
  private static List<Fact> inconclusiveFacts(Event.Inconclusive ended) {
    var run =
        List.of(
            Summary.NO_COUNTEREXAMPLE,
            "after " + Text.counted(ended.tries(), "try", "tries"),
            "seed " + ended.seed());
    var facts = new ArrayList<Fact>();
    facts.add(new Fact("last run", String.join(" · ", run)));
    facts.add(new Fact("started", ended.fixed().started()));
    // stripped, as a line four spaces in is taken for the long form's
    var said = ended.rendered().lines().map(String::strip).filter(line -> !line.isEmpty());
    facts.add(new Fact("it said", said.toList()));
    ended.rerunUnsaid().ifPresent(rerun -> facts.add(new Fact("rerun", rerun)));
    return facts;
  }

  /** The saved counterexample, by its id and file, or none. */
  private static String savedSaid(Found found) {
    return found
        .saved()
        .map(saved ->
            saved.idFor(found.property().id())
                + " saved in "
                + Reports.shown(saved.file(), found.project())
                + ", replayed first next run")
        .orElse("none saved");
  }

  /**
   * The facts, each name right-aligned so the colons line up, a value's later lines hanging under
   * its first; a line of the long form, already indented, as it is.
   */
  private String aligned(List<Fact> facts) {
    int width = facts.stream().mapToInt(fact -> fact.name().length()).max().orElse(0) + 1;
    var out = new StringBuilder();
    for (var fact : facts) {
      var label =
          " ".repeat(width - fact.name().length() - 1)
              + Text.paint(said.color(), Text.DIM, fact.name() + ":");
      for (int index = 0; index < fact.lines().size(); index++) {
        var line = fact.lines().get(index);
        if (index == 0) {
          out.append("  ").append(label).append(' ').append(line).append('\n');
        } else if (line.startsWith("    ")) {
          out.append(dimLabel(line)).append('\n');
        } else {
          out.append("  ").append(" ".repeat(width)).append(' ').append(line).append('\n');
        }
      }
    }
    return out.toString();
  }

  /**
   * A long-form line with its label dim: a fact's first line is four spaces in, its label up to the
   * first colon; a line after it, six in, has none.
   */
  private String dimLabel(String line) {
    var rest = line.substring(4);
    int colon = rest.indexOf(':');
    if (rest.startsWith(" ") || colon < 0) {
      return line;
    }
    return "    "
        + Text.paint(said.color(), Text.DIM, rest.substring(0, colon + 1))
        + rest.substring(colon + 1);
  }

  /** The {@code Next:} line. */
  private String next(Found found) {
    return " "
        + Text.paint(said.color(), Text.BLUE, "Next:")
        + " "
        + Text.paint(said.color(), Text.CYAN, nextCommand(found))
        + "\n\n";
  }

  /**
   * What to run next: explain the property that took its place; else pin or propose a
   * counterexample; else explain an outcome; else run it.
   */
  private String nextCommand(Found found) {
    var spelling = said.spelling();
    if (found.replacedBy().isPresent()) {
      return spelling.command("explain", "--property=" + Text.quoted(found.replacedBy().get()));
    }
    if (found.saved().isPresent()) {
      var saved = "--id=" + found.saved().get().idFor(found.property().id());
      return spelling.command("example", saved)
          + " · "
          + spelling.command("example", saved, "--propose", "--reason=\"<why>\"");
    }
    var id = Module.header(found.property());
    var outcomes = found.passed().flatMap(Event.Passed::outcomes);
    if (outcomes.isPresent()) {
      var first = outcomes.get().stream().findFirst().map(Event.Outcome::name).orElse("<outcome>");
      return spelling.command(
          "explain", "--property=" + Text.quoted(id), "--outcome=" + Text.quoted(first));
    }
    return spelling.command("run", "--only=" + Text.quoted(id));
  }

  /** About this property: its id, its domains, where its corpus is kept, and what runs it. */
  private String about(Found found) {
    var name = " About this property ";
    var rule = Text.RULE.repeat(64 - name.length());
    var property = found.property();
    var facts =
        List.of(
            new Fact("id", property.id() + ", as the manifest names it"),
            new Fact("domains", property.domains()),
            new Fact("corpus key", property.key() + ", the directory its inputs are kept in"),
            new Fact(
                "runs under",
                property.task().orElse("the host's default")
                    + ", in "
                    + (found.module().root()
                        ? "the build's root"
                        : "module " + found.module().path())));
    return Text.paint(said.color(), Text.BOLD, name + rule) + "\n" + aligned(facts);
  }

  /** The model a pass followed, and its outcomes. */
  private record Followed(Event.Model model, List<Event.Outcome> outcomes) {}

  /**
   * One outcome of the model a property followed: where it sits in the model, its share of the last
   * run, and the smallest input that reached it.
   */
  private String outcomeCard(Found found, String named) {
    var property = Module.header(found.property());
    var followed = followed(found, property);
    var names = followed.outcomes().stream().map(Event.Outcome::name).toList();
    int place = names.indexOf(named);
    if (place < 0) {
      throw unknownOutcome(found, property, named, names);
    }
    boolean color = said.color();
    return "  "
        + Text.paint(color, Text.BOLD, "OUTCOME")
        + "  "
        + Text.paint(color, Text.BOLD, named)
        + " "
        + Text.paint(color, Text.DIM, "of " + followed.model().name())
        + "\n"
        + located(found)
        + "\n"
        + aligned(outcomeFacts(property, followed, place));
  }

  /** The model {@code found}'s last run followed; refused when it didn't pass, or followed none. */
  private Followed followed(Found found, String property) {
    var again = said.spelling().command("explain", "--property=" + Text.quoted(property));
    var passed = found.passed();
    if (passed.isEmpty()) {
      throw Failure.Code.UNKNOWN_OUTCOME.with(
          property
              + "'s last run didn't pass, so it says nothing of its model's outcomes. To see what"
              + " it knows:\n  "
              + again);
    }
    var model = passed.get().model();
    var outcomes = passed.get().outcomes();
    if (model.isEmpty() || outcomes.isEmpty()) {
      throw Failure.Code.UNKNOWN_OUTCOME.with(
          property + " follows no model, so it has no outcomes. To see what it knows:\n  " + again);
    }
    return new Followed(model.get(), outcomes.get());
  }

  /**
   * An outcome's facts: the property, the model, where the outcome sits among the model's, what it
   * means, its share of the last run and the smallest input that reached it.
   */
  private static List<Fact> outcomeFacts(String property, Followed followed, int place) {
    var model = followed.model();
    var outcomes = followed.outcomes();
    var outcome = outcomes.get(place);
    var names = outcomes.stream().map(Event.Outcome::name).toList();
    var version = model.version().map(each -> " " + each).orElse(", no version");
    long total = outcomes.stream().mapToLong(Event.Outcome::count).sum();
    return List.of(
        new Fact("property", property),
        new Fact("model", model.name() + version + " (" + model.kind() + ")"),
        new Fact(
            "place",
            "outcome " + (place + 1) + " of " + names.size() + ": " + String.join(", ", names)),
        new Fact("means", outcome.about().orElse("the model doesn't say")),
        new Fact("last run", outcomeRun(outcome, total)),
        new Fact("smallest", smallest(outcome)));
  }

  /** An outcome's share of the last run, or why it can't come up. */
  private static String outcomeRun(Event.Outcome outcome, long total) {
    return outcome
        .unreachable()
        .map(why -> "unreachable, as .unreachable said: " + why)
        .orElseGet(() ->
            Text.thousands(outcome.count())
                + " of "
                + Text.thousands(total)
                + " tries ("
                + share(outcome.count(), total)
                + ")");
  }

  /** The smallest input that reached an outcome, or why there's none. */
  private static String smallest(Event.Outcome outcome) {
    if (outcome.smallest().isPresent()) {
      return outcome.smallest().get();
    }
    return outcome.count() == 0
        ? "none: no try reached it"
        : "not kept: the library that ran it doesn't keep one";
  }

  /** The model has no outcome {@code named}: the one close name, as typed again; else them all. */
  private Failure unknownOutcome(Found found, String property, String named, List<String> names) {
    var said = property + "'s model has no outcome " + named + ".";
    var known = List.of(new Module.Known(found.module(), found.property()));
    var close = Similar.closest(named, names);
    var line =
        close.flatMap(
            instead -> new Select(known, args, this.said.spelling()).again(named, instead));
    if (close.isPresent() && line.isPresent()) {
      return Failure.Code.UNKNOWN_OUTCOME.with(
          said + " There's one called " + close.get() + ".\n" + line.get());
    }
    return Failure.Code.UNKNOWN_OUTCOME.with(said + " Its outcomes: " + Text.listed(names) + ".");
  }
}
