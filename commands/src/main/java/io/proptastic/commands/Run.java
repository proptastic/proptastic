package io.proptastic.commands;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * {@code run} around a build that runs the tests itself, as a plugin's is: before it, the
 * properties chosen and the variables the tests get; after it, the answer, made from the events the
 * run wrote alone, as proptastic-rs's {@code run} makes it.
 *
 * @param asked what was asked, by the CLI's names
 * @param args the line as typed, the CLI's words, the command first
 * @param said how the answer is written
 */
public record Run(Options asked, List<String> args, Said said) {
  /**
   * How the answer is written: {@code full}, {@code concise}, {@code agent} or {@code jsonl}, in
   * colour or not, each command offered spelled as the build writes it.
   */
  public record Said(String format, boolean color, Spelling spelling) {
    /**
     * Whether the answer is written as the run goes, a line at a time: {@code agent} and {@code
     * jsonl}.
     */
    public boolean streams() {
      return format.equals("agent") || format.equals("jsonl");
    }

    /**
     * How a plugin writes its answer, decided once where the CLI decides by the terminal: {@code
     * --format}, else {@code PROPTASTIC_FORMAT}, else {@code agent} under {@code PROPTASTIC_AGENT},
     * else {@code concise}; colour only when {@code --color=always} or {@code FORCE_COLOR} asks.
     */
    public static Said of(Options options, Spelling spelling, Map<String, String> environment) {
      var format =
          options
              .value("format")
              .or(() -> Optional.ofNullable(environment.get("PROPTASTIC_FORMAT")))
              .orElse(agent(environment) ? "agent" : "concise");
      var color =
          options.value("color").or(() -> Optional.ofNullable(environment.get("PROPTASTIC_COLOR")));
      boolean colored =
          color.map("always"::equals).orElse(false)
              || (color.isEmpty() && !environment.getOrDefault("FORCE_COLOR", "").isEmpty());
      return new Said(format, colored, spelling);
    }

    private static boolean agent(Map<String, String> environment) {
      return List.of("1", "true", "on").contains(environment.getOrDefault("PROPTASTIC_AGENT", ""));
    }
  }

  /**
   * What a plugin needs before its build: the properties chosen, what they were among, and the
   * classes to run whole beside them, as a property may have been added to one since the manifest.
   */
  public record Plan(List<Module.Known> known, List<Module.Known> chosen, List<Whole> whole) {
    /** The properties chosen of those known, and no class run whole. */
    public Plan(List<Module.Known> known, List<Module.Known> chosen) {
      this(known, chosen, List.of());
    }

    /** Whether no manifest has a property yet, so the build runs every test to register them. */
    public boolean first() {
      return known.isEmpty();
    }
  }

  /**
   * The reports in {@code dirs} as they were before a build ran, so the reports after it are the
   * ones it wrote: a build tool that leaves the last run's reports, as Maven's Surefire does, isn't
   * read as this run's, whatever the file system's time is to.
   */
  public record Before(Map<java.nio.file.Path, String> contents) {
    /** The reports in {@code dirs} as they are now, to compare the build's reports against. */
    public static Before of(List<java.nio.file.Path> dirs) {
      var contents = new LinkedHashMap<java.nio.file.Path, String>();
      for (var dir : dirs) {
        for (var file : Listing.files(dir, ".xml")) {
          try {
            contents.put(file, java.nio.file.Files.readString(file));
          } catch (java.io.IOException e) {
            // left out: a report that can't be read now couldn't be read before the build either
          }
        }
      }
      return new Before(contents);
    }
  }

  /** What the build did: whether it passed, and how it said it didn't. */
  public record Built(boolean passed, String exited, List<String> tail) {
    /**
     * Whether the tests that ran all passed, from the JUnit XML reports in {@code dirs}, and the
     * reports of those that didn't, the first ten.
     */
    public static Built of(List<java.nio.file.Path> dirs) {
      return of(dirs, new Before(Map.of()));
    }

    /**
     * As {@link #of(List)}, of the reports the build wrote: those in {@code dirs} that weren't in
     * {@code before}, or changed since it. A build tool that leaves the last run's reports, as
     * Maven's Surefire does, isn't read as this run's.
     */
    public static Built of(List<java.nio.file.Path> dirs, Before before) {
      var failing = new ArrayList<String>();
      for (var dir : dirs) {
        for (var file : Listing.files(dir, ".xml")) {
          try {
            var text = java.nio.file.Files.readString(file);
            if (text.equals(before.contents().get(file))) {
              continue;
            }
            if (text.contains("<failure") || text.contains("<error")) {
              failing.add(file.getFileName().toString());
            }
          } catch (java.io.IOException e) {
            failing.add(file.toString());
          }
        }
      }
      return new Built(failing.isEmpty(), "Its tests failed", failing.stream().limit(10).toList());
    }
  }

  /**
   * Where the run was: the build's modules, proptastic's directory of the project the reports go
   * in, where the command was typed, and the tool's version.
   */
  public record Where(
      List<Module> modules, java.nio.file.Path files, java.nio.file.Path cwd, String version) {}

  /** The answer: what goes to stdout and to stderr, and the exit it means. */
  public record Answer(String stdout, String stderr, int exit) {}

  /**
   * The properties the manifests in {@code modules} have, and those the options choose. {@code
   * --seed} and {@code --replay}'s token are checked first, before any manifest, as the tests would
   * each refuse a wrong one.
   */
  public Plan plan(List<Module> modules) {
    Seed.asked(asked, args, said.spelling());
    Replay.token(asked);
    var known = Module.known(modules);
    var chosen = new Select(known, args, said.spelling()).selected(asked);
    boolean bare = !Select.chooses(asked);
    var gradle = said.spelling().style() == Spelling.Style.TASK;
    var whole = bare && !known.isEmpty() ? Whole.added(modules, known, gradle) : List.<Whole>of();
    return new Plan(known, chosen, whole);
  }

  /**
   * The variables the tests run with: each setting asked for, and {@code PROPTASTIC_COMMANDS} the
   * plugin's command, so a rerun line is its; {@code PROPTASTIC_EVENTS} is left out, as the run is
   * read from its events.
   */
  public Map<String, String> variables(String commands) {
    var variables = new LinkedHashMap<String, String>();
    variables.put("PROPTASTIC_COMMANDS", commands);
    for (var setting : List.of("seed", "tries", "profile", "color")) {
      asked
          .value(setting)
          .ifPresent(value ->
              variables.put("PROPTASTIC_" + setting.toUpperCase(java.util.Locale.ROOT), value));
    }
    if (asked.flag("replay")) {
      replayed(variables);
    }
    flagged(variables);
    return variables;
  }

  /** {@code --replay}'s variable: no new tries, or its token. */
  private void replayed(Map<String, String> variables) {
    asked
        .value("tries")
        .ifPresent(tries -> {
          throw Failure.Code.OPTION_VALUE.with(
              "--replay runs no new tries, so it doesn't go with --tries="
                  + tries
                  + ": give one or the other.");
        });
    Replay.token(asked)
        .ifPresentOrElse(
            token -> variables.put("PROPTASTIC_REPLAY", token),
            () -> variables.put("PROPTASTIC_TRIES", "0"));
  }

  private void flagged(Map<String, String> variables) {
    if (asked.flag("no-shrink")) {
      variables.put("PROPTASTIC_SHRINK", "false");
    }
    if (asked.flag("statistics")) {
      variables.put("PROPTASTIC_STATISTICS", "on");
    }
    if (asked.flag("tokens")) {
      variables.put("PROPTASTIC_TOKENS", "on");
    }
  }

  /**
   * The answer to the build {@code built}, begun at {@code start}, its report begun: what the
   * events since say of the properties that ran, the reports written, and the exit.
   */
  public Answer after(Plan plan, Report report, Built built, Where where) {
    var after = Module.known(where.modules());
    report.registered = plan.first() ? Optional.of((long) after.size()) : Optional.empty();
    report.chosen.addAll(ids(plan.chosen()));
    var added = after.stream().filter(each -> !plan.first() && !has(plan.known(), each)).toList();
    report.added.addAll(ids(added));
    var ranNow = new ArrayList<Module.Known>(plan.first() ? after : plan.chosen());
    if (!plan.first()) {
      ranNow.addAll(added);
    }
    long start = Moment.parse(report.started).orElse(0L);
    for (var each : ranNow) {
      var event =
          Event.read(each.module().files(), each.property().id())
              .filter(found -> found.startedSince(start));
      report.sort(each.property().id(), event);
    }
    report.overridden.addAll(Overridden.of(asked, ran(after, report)));
    return answered(report, after, built, where);
  }

  private static boolean has(List<Module.Known> known, Module.Known each) {
    return known.stream().anyMatch(had -> had.property().id().equals(each.property().id()));
  }

  private Answer answered(Report report, List<Module.Known> after, Built built, Where where) {
    boolean failedHost = report.failures() == 0 && !built.passed();
    if (!failedHost && report.passed.isEmpty() && report.failures() == 0) {
      throw nothingRan(report, said.spelling().command("doctor"));
    }
    int exit = failedHost ? Failure.Code.HOST_FAILED.exit() : report.failures() == 0 ? 0 : 1;
    var sources =
        new Reports.Sources("run", asked, after, where.files(), where.cwd(), where.version());
    Reports.write(Reports.asked(asked), report, sources, exit);
    if (failedHost) {
      return hostFailed(report, built);
    }
    return new Answer(rendered(report, exit), "", exit);
  }

  /** {@code report} in the format asked for. */
  String rendered(Report report, int exit) {
    return switch (said.format()) {
      case "jsonl" -> Formats.jsonl(report, exit);
      case "agent" -> new Formats(said.spelling()).agent(report, Formats.token(report.printed()));
      default ->
          new Summary(said.color(), said.format().equals("concise"), said.spelling())
              .render(report);
    };
  }

  /** The build failed and no property did: what's known, its last lines, and how to see why. */
  public Answer hostFailed(Report report, Built built) {
    var headline =
        report.passed.isEmpty()
            ? "the build failed before any property ran."
            : "the build failed, and no property did: a test that isn't a property failed, or the"
                + " build did.";
    var tail =
        built.tail().isEmpty()
            ? "."
            : ". Its last lines:\n"
                + String.join("\n", built.tail().stream().map(line -> "  " + line).toList());
    var failure =
        Failure.Code.HOST_FAILED.with(
            headline
                + "\n"
                + built.exited()
                + tail
                + "\nTo see why, run it as proptastic did:\n  "
                + report.ran);
    var stdout = failedOut(report, failure);
    return new Answer(stdout, failure.rendered(), failure.code().exit());
  }

  private String failedOut(Report report, Failure failure) {
    return switch (said.format()) {
      case "jsonl" -> {
        var lines = new StringBuilder(JsonOut.write(Formats.started(report))).append('\n');
        report.lines.forEach(line -> lines.append(line).append('\n'));
        yield lines.append(failure.event()).append('\n').toString();
      }
      case "agent" -> failure.event() + "\n";
      default ->
          new Summary(said.color(), said.format().equals("concise"), said.spelling())
              .render(report);
    };
  }

  /** Stopped as the build tool stops it: nothing it left is reported. */
  public String stopped() {
    var words = args.stream().map(Run::word).toList();
    var shown =
        said.spelling().style() == Spelling.Style.CLI || words.isEmpty()
            ? "proptastic " + String.join(" ", words)
            : said.spelling()
                .command(words.get(0), words.subList(1, words.size()).toArray(String[]::new));
    return "proptastic: stopped with Ctrl-C, so the build was stopped and nothing it left is"
        + " reported. To run it again:\n  "
        + shown
        + "\n";
  }

  private static String word(String arg) {
    int equals = arg.indexOf('=');
    if (equals >= 0
        && arg.startsWith("-")
        && Text.quoted(arg.substring(0, equals)).equals(arg.substring(0, equals))
        && equals < arg.length() - 1) {
      return arg.substring(0, equals) + "=" + Text.quoted(arg.substring(equals + 1));
    }
    return Text.quoted(arg);
  }

  /** The build passed, and no property chosen wrote an event; {@code doctor} says why. */
  private static Failure nothingRan(Report report, String doctor) {
    if (!report.warnings.isEmpty()) {
      return Failure.Code.OTHER.with(
          report.ran + " passed, and no property ran. " + String.join(" ", report.warnings));
    }
    if (report.registered.isPresent()) {
      return Failure.Code.OTHER.with(
          report.ran
              + " ran every test, and none was a property: no test called forAll, so there's"
              + " nothing for proptastic to run.\nTo see why: "
              + doctor);
    }
    return Failure.Code.OTHER.with(
        report.ran
            + " passed, and none of the properties chosen ran: "
            + String.join(", ", report.missing)
            + ". If they're gone or renamed, delete the manifest, properties.json, and run again to"
            + " register the properties afresh.");
  }

  /** The properties that ran, each with whether its saved counterexample failed again. */
  private static List<Overridden.Ran> ran(List<Module.Known> after, Report report) {
    var ran = new ArrayList<Overridden.Ran>();
    for (var each : after) {
      var id = each.property().id();
      var failed = report.failed.stream().filter(fail -> fail.id().equals(id)).findFirst();
      boolean replayed =
          failed.flatMap(fail -> fail.event().tries()).filter(tries -> tries == 0).isPresent();
      if (report.events.containsKey(id)) {
        ran.add(new Overridden.Ran(each.property(), replayed));
      }
    }
    return ran;
  }

  private static List<String> ids(List<Module.Known> known) {
    return known.stream().map(each -> each.property().id()).toList();
  }
}
