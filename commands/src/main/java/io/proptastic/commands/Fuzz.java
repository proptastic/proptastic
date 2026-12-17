package io.proptastic.commands;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * {@code fuzz}: a search for a counterexample for as long as it's given, the corpus first (decision
 * 56), as proptastic-rs's {@code fuzz.rs} answers it. The search is the plugin's: {@link Guided},
 * fuzz's worker on the tests' own class path and JDK with the agent, or, when that can't run,
 * {@link Rounds} of the build. Either way it never says a property passed: {@code searched 31m ·
 * 2.1M tries · 1,204 of 3,977 branches in com/example · nothing found}. It exits 1 for a
 * counterexample, 130 when stopped, and 3 when a pinned example or saved counterexample fails
 * before the search, or an input hangs.
 *
 * @param asked what was asked, by the CLI's names
 * @param args the line as typed, the CLI's words, the command first
 * @param said how the answer is written
 */
public record Fuzz(Options asked, List<String> args, Run.Said said) {
  /** How long a search of one property lasts before the next, when {@code --for} doesn't say. */
  public static final Duration SLICE = Duration.ofSeconds(60);

  private static final Pattern DURATION = Pattern.compile("(?<amount>[0-9]+)(?<unit>ms|s|m|h)");

  private static final Pattern SEED = Pattern.compile("0x(?<hex>[0-9a-fA-F]{1,16})");

  /** The options that shape a search, as {@code Next:} gives them back to search again. */
  private static final List<String> SHAPING =
      List.of("tries", "for", "workers", "only", "at", "cover");

  /**
   * What to search, for how long, and how.
   *
   * @param chosen the properties chosen
   * @param budget {@code --for}; none searches until stopped
   * @param tries {@code --tries}: a property's search stops after this many
   * @param workers {@code --workers}
   * @param cover {@code --cover}, or the chosen test classes' packages, as the agent takes them
   * @param seed {@code --seed}, or one drawn: every search's seed is drawn from it (decision 169)
   */
  public record Plan(
      List<Module.Known> chosen,
      Optional<Duration> budget,
      Optional<Long> tries,
      int workers,
      String cover,
      long seed) {
    /** The seed as the first line and the summary print it: {@code 0x5eed}. */
    public String seedShown() {
      return Split.hex(seed);
    }

    /** Whether a count of tries, and no time, ends each search: it searches each property once. */
    public boolean counted() {
      return tries.isPresent() && budget.isEmpty();
    }
  }

  /**
   * The plan the options make of the properties {@code modules}' manifests have. The seed is
   * checked first, as the CLI checks it reading its line, before any manifest.
   */
  public Plan plan(List<Module> modules) {
    long seed = seed();
    var known = Module.known(modules);
    if (known.isEmpty()) {
      throw Failure.Code.OTHER.with(
          "fuzz searches the properties a run has registered, and none has here yet. To run"
              + " every test once, and register them:\n  "
              + said.spelling().command("run"));
    }
    var chosen =
        new Select(known, args, said.spelling()).chosen(asked.values("only"), asked.values("at"));
    var budget = asked.value("for").map(Fuzz::checkedDuration);
    var tries = asked.value("tries").map(Fuzz::checkedTries);
    var cover = asked.value("cover").map(Fuzz::covered).orElseGet(() -> packages(chosen));
    return new Plan(chosen, budget, tries, workers(), cover, seed);
  }

  /** {@code --seed}, or one drawn at random. */
  private long seed() {
    var given = asked.value("seed");
    if (given.isEmpty()) {
      return new SecureRandom().nextLong();
    }
    var value = given.get();
    var matched = SEED.matcher(value);
    if (matched.matches()) {
      return Long.parseUnsignedLong(matched.group("hex"), 16);
    }
    var wrong =
        "--seed takes 0x and up to 16 hex digits, as a failure prints the seed, not " + value;
    if (SEED.matcher("0x" + value).matches()) {
      // a seed copied without its 0x: the line again, with it
      var typed = "--seed=" + value;
      var line = args.stream().skip(1).map(word -> word.equals(typed) ? "--seed=0x" + value : word);
      wrong += ".\n  " + said.spelling().command("fuzz", line.toArray(String[]::new));
    }
    throw Failure.Code.OPTION_VALUE.with(wrong);
  }

  /** What searches again as {@code plan} searched: its seed, then the options that shaped it. */
  List<String> again(Plan plan) {
    var words = new ArrayList<String>();
    words.add("--seed=" + plan.seedShown());
    for (var name : SHAPING) {
      asked.values(name).forEach(value -> words.add("--" + name + "=" + Text.quoted(value)));
    }
    return words;
  }

  private int workers() {
    var given = asked.value("workers");
    if (given.isEmpty()) {
      return 1;
    }
    try {
      int workers = Integer.parseInt(given.get());
      if (workers > 0) {
        return workers;
      }
    } catch (NumberFormatException e) {
      // not a number: said below, as one below 1 is
    }
    throw Failure.Code.OPTION_VALUE.with(
        "--workers takes how many workers search at once, a whole number from 1, not "
            + given.get()
            + ":\n  "
            + said.spelling().command("fuzz", "--workers=2"));
  }

  private static Duration checkedDuration(String value) {
    boolean whole = DURATION.matcher(value).matches() || iso(value).isPresent();
    if (!whole || duration(value).isZero()) {
      throw Failure.Code.OPTION_VALUE.with(
          "--for takes a duration, such as 90s, 30m, 2h or PT30M, not " + value);
    }
    return duration(value);
  }

  private static long checkedTries(String value) {
    try {
      return Long.parseUnsignedLong(value);
    } catch (NumberFormatException e) {
      throw Failure.Code.OPTION_VALUE.with("--tries takes a whole number, not " + value);
    }
  }

  /**
   * {@code 500ms}, {@code 90s}, {@code 30m}, {@code 2h}, or ISO-8601's {@code PT30M}, as the budget
   * takes one; nothing read, or a time below zero, is no time at all.
   */
  public static Duration duration(String value) {
    var matched = DURATION.matcher(value);
    if (!matched.lookingAt()) {
      return iso(value).orElse(Duration.ZERO);
    }
    long amount = Long.parseLong(matched.group("amount"));
    return switch (matched.group("unit")) {
      case "ms" -> Duration.ofMillis(amount);
      case "m" -> Duration.ofMinutes(amount);
      case "h" -> Duration.ofHours(amount);
      default -> Duration.ofSeconds(amount);
    };
  }

  /** ISO-8601's {@code PT30M}, as {@link Duration#parse} reads it, when it's no time or more. */
  private static Optional<Duration> iso(String value) {
    try {
      return Optional.of(Duration.parse(value)).filter(parsed -> !parsed.isNegative());
    } catch (DateTimeParseException e) {
      return Optional.empty();
    }
  }

  /** {@code --cover}'s packages as the agent takes them: {@code com.example,org/x} is so. */
  public static String covered(String given) {
    var packages = new ArrayList<String>();
    for (var each : given.split(",", -1)) {
      var trimmed = each.strip();
      if (!trimmed.isEmpty()) {
        packages.add(trimmed.replace('.', '/').replaceAll("/+$", "") + "/");
      }
    }
    return String.join(",", packages);
  }

  /** The packages of {@code chosen}'s test classes, as the agent takes them, in order. */
  public static String packages(List<Module.Known> chosen) {
    var packages = new TreeSet<String>(JsonOut.BY_CODE_POINT);
    for (var each : chosen) {
      var className = each.property().className();
      int dot = className.lastIndexOf('.');
      if (dot >= 0) {
        packages.add(className.substring(0, dot).replace('.', '/') + "/");
      }
    }
    return String.join(",", packages);
  }

  /** Refuses a property whose chain fixes its seed: it'd be searched on one stream all along. */
  public void refuseFixedSeed(Plan plan) {
    var fixed =
        plan.chosen().stream().filter(each -> each.property().seeded().equals("chain")).findFirst();
    if (fixed.isEmpty()) {
      return;
    }
    var property = fixed.get().property();
    var place = property.at().map(at -> ", at " + at.path() + ":" + at.line()).orElse("");
    var hex = property.seed().replaceFirst("^0x", "");
    throw Failure.Code.FIXED_SEED.with(
        Module.shown(property)
            + " fixes its seed in its chain, .seed(0x"
            + hex.substring(0, Math.min(4, hex.length()))
            + "…)"
            + place
            + ", so fuzz would search one stream round after round. "
            + others(plan));
  }

  /** How to search the properties whose seed isn't fixed, or to free the one that is. */
  private String others(Plan plan) {
    return plan.chosen().stream()
        .filter(each -> !each.property().seeded().equals("chain"))
        .findFirst()
        .map(each ->
            "To search the others:\n  "
                + said.spelling()
                    .command("fuzz", "--only=" + Text.quoted(Module.header(each.property()))))
        .orElse("Take .seed(…) off its chain, then fuzz it.");
  }

  /**
   * The answer to a search: a failure before it, a build that failed, a hang, a counterexample or
   * nothing found; the reports written. {@code report} has the run's command, project and start.
   */
  public Run.Answer answer(Searched searched, Plan plan, Report report, Run.Where where) {
    searched.before.ifPresent(before -> failedBefore(before));
    searched.hostFailed.ifPresent(tail -> hostFailed(tail, searched));
    int exit = searched.found.isPresent() ? 1 : searched.stopped ? 130 : 0;
    FuzzAnswer.fill(report, searched, plan, where.cwd());
    var sources =
        new Reports.Sources(
            "fuzz", asked, plan.chosen(), where.files(), where.cwd(), where.version());
    Reports.write(Reports.asked(asked), report, sources, exit);
    if (!searched.hangs.isEmpty()) {
      throw hung(searched, where);
    }
    var stdout =
        switch (said.format()) {
          case "jsonl" -> Formats.jsonl(report, exit);
          case "agent" -> {
            var data = new StringBuilder();
            report.failed.forEach(fail -> data.append(fail.event().rendered()));
            yield new Formats(said.spelling()).agent(report, Formats.token(data.toString()));
          }
          default -> new FuzzAnswer(said, again(plan)).summary(searched, plan, report);
        };
    return new Run.Answer(stdout, "", exit);
  }

  private void failedBefore(Searched.Before before) {
    throw Failure.Code.FAILED_BEFORE_SEARCH.with(
        before.property()
            + " failed before its search began, on a pinned example or its saved counterexample: "
            + before.said()
            + "\nFix that first, then fuzz. To see it:\n  "
            + said.spelling().command("run", "--only=" + Text.quoted(before.property())));
  }

  private static void hostFailed(List<String> tail, Searched searched) {
    var lines = tail.stream().map(line -> "  " + line).toList();
    throw Failure.Code.HOST_FAILED.with(
        "the build failed in a round, and no property did. Its last lines:\n"
            + String.join("\n", lines)
            + "\nTo see why, run it as proptastic did:\n  "
            + searched.ran);
  }

  /** An input ran past its limit: the file the worker wrote it to, and how to search again. */
  private Failure hung(Searched searched, Run.Where where) {
    var file = Reports.shown(searched.hangs.get(0), where.cwd());
    var property = searched.found.map(found -> " of " + found.property()).orElse("");
    return Failure.Code.INPUT_HUNG.with(
        "an input"
            + property
            + " ran past its limit, so the worker stopped; it's in "
            + file
            + ", its choices in the corpus's form. To search again, the hang aside:\n  "
            + said.spelling().command("fuzz"));
  }
}
