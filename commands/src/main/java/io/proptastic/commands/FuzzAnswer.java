package io.proptastic.commands;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * What {@code fuzz} says of a search, as proptastic-rs's {@code fuzz.rs} says it: the report filled
 * from it, and the human answer, each find's card and what to run next, the notes, then the line
 * that says what was searched.
 *
 * @param said how the answer is written
 * @param again the options that search again as this search did, its seed first (decision 169)
 * @param cwd where the command ran, which the files are shown from
 */
record FuzzAnswer(Run.Said said, List<String> again, Path cwd) {
  /** {@code AMBER}, the colour of a note's {@code !}. */
  private static final String AMBER = "33";

  private static final String ROUNDS = "host rounds, not coverage-guided: ";

  /**
   * The run's report, from what the search did: what was searched, each property it found a
   * counterexample for, then each that already failed.
   */
  void fill(Report report, Searched searched, Fuzz.Plan plan) {
    report.ran = searched.ran;
    report.chosen.addAll(plan.chosen().stream().map(each -> each.property().id()).toList());
    report.durationMs = searched.elapsed.toMillis();
    report.warnings.addAll(notes(searched));
    report.fuzz = Optional.of(json(searched, plan, cwd));
    // in the order the properties were chosen, whichever worker was first to find
    failures(plan, found(searched), 0).forEach((id, event) -> report.sort(id, Optional.of(event)));
    // a property that failed with no event this time has only an earlier run's
    long start = Moment.parse(report.started).orElse(0L);
    failures(plan, already(searched), start)
        .forEach((id, event) -> report.sort(id, Optional.of(event)));
  }

  private static List<String> found(Searched searched) {
    return searched.found.stream().map(Searched.Found::property).toList();
  }

  private static List<String> already(Searched searched) {
    return searched.already.stream().map(Searched.Already::id).toList();
  }

  /** The failure of each of {@code ids} since {@code start}, in the order they were chosen. */
  private static Map<String, Event> failures(Fuzz.Plan plan, List<String> ids, long start) {
    var failures = new LinkedHashMap<String, Event>();
    for (var each : plan.chosen()) {
      var id = each.property().id();
      if (ids.contains(id)) {
        Event.read(each.module().files(), id)
            .filter(event -> event instanceof Event.Failed && event.startedSince(start))
            .ifPresent(event -> failures.put(id, event));
      }
    }
    return failures;
  }

  /** The report's {@code fuzz}: what was searched, and how. */
  private static Map<String, @Nullable Object> json(Searched searched, Fuzz.Plan plan, Path cwd) {
    boolean guided = searched.reached.isPresent();
    var json =
        JsonOut.object(
            "guided",
            guided,
            "why",
            why(searched),
            "cover",
            guided ? plan.cover() : null,
            "seed",
            plan.seedShown());
    json.putAll(counts(searched, cwd));
    return json;
  }

  /** What the search counted, and the inputs it wrote. */
  private static Map<String, @Nullable Object> counts(Searched searched, Path cwd) {
    var json =
        JsonOut.object(
            "durationMs", searched.elapsed.toMillis(),
            "tries", searched.tries,
            "valid", searched.valid);
    json.putAll(
        JsonOut.object(
            "branchesReached", searched.reached,
            "branchesLoaded", searched.loaded,
            "kept", searched.kept,
            "found", found(searched),
            "alreadyFailing", already(searched),
            "hangs", shown(searched.hangs.stream().map(Searched.Hang::file).toList(), cwd),
            "crashes", shown(searched.crashes, cwd)));
    return json;
  }

  /** Why the search wasn't coverage-guided, from its note. */
  private static Optional<String> why(Searched searched) {
    return searched.notes.stream()
        .filter(note -> note.startsWith(ROUNDS))
        .map(note -> note.substring(ROUNDS.length()))
        .findFirst();
  }

  private static List<String> shown(List<Path> files, Path cwd) {
    return files.stream().map(file -> Reports.shown(file, cwd)).toList();
  }

  /** The human answer. */
  String summary(Searched searched, Fuzz.Plan plan, Report report) {
    var out = new StringBuilder();
    var found = found(searched);
    report.failed.stream()
        .filter(fail -> found.contains(fail.id()))
        .forEach(fail -> out.append(card(fail)));
    boolean color = said.color();
    for (var note : notes(searched)) {
      out.append(' ').append(Text.paint(color, AMBER, "!")).append(' ').append(note).append('\n');
    }
    if (!report.reports.isEmpty()) {
      out.append(" Reports  ").append(String.join(" · ", report.reports)).append('\n');
    }
    if (out.length() > 0) {
      out.append('\n');
    }
    return out.append(said(searched, plan)).append('\n').toString();
  }

  /**
   * What the person should know beside the finds: the properties not searched as they already fail,
   * each with how to see it, the inputs that hung, then the search's own notes.
   */
  private List<String> notes(Searched searched) {
    var notes = new ArrayList<String>();
    for (var failing : searched.already) {
      notes.add(
          failing.name()
              + " already fails, so fuzz didn't search it"
              + colon(failing.said()).replaceAll("\\.+$", "")
              + ". To see it: "
              + said.spelling().command("run", "--only=" + Text.quoted(failing.id())));
    }
    for (var hang : searched.hangs) {
      notes.add(
          "an input of "
              + hang.property()
              + " ran past its limit, so its search ended there; it's in "
              + Reports.shown(hang.file(), cwd)
              + ", its choices in the corpus's form");
    }
    notes.addAll(searched.notes);
    return notes;
  }

  /** {@code : } and the first line of what a failure {@code said}, where it said something. */
  static String colon(String said) {
    var first = said.lines().findFirst().orElse("").strip();
    return first.isEmpty() ? "" : ": " + first;
  }

  /** A counterexample found: its header, the failure as it printed, and what to run next. */
  private String card(Report.Fail fail) {
    boolean color = said.color();
    var name = " Found ";
    var out = new StringBuilder(name).append(Text.RULE.repeat(Text.RULE_WIDTH - name.length()));
    var event = fail.event();
    var property = event.stamp().map(Event.Stamp::property).orElse("");
    out.append("\n\n  ")
        .append(Text.paint(color, Text.RED, Text.FAIL))
        .append(' ')
        .append(Text.paint(color, Text.BOLD, property))
        .append("  counterexample ")
        .append(Text.paint(color, Text.CYAN, event.id().orElse("-")))
        .append('\n');
    event
        .rendered()
        .lines()
        .forEach(line -> out.append(("    " + line + "\n").replace("    \n", "\n")));
    out.append("\n ")
        .append(Text.paint(color, Text.BLUE, "Next:"))
        .append(' ')
        .append(next(fail))
        .append(" · search again: ")
        .append(said.spelling().command("fuzz", again.toArray(String[]::new)));
    return out.append("\n\n").toString();
  }

  /** What to run next: the counterexample shown, or proposed; the property, when it has no id. */
  private String next(Report.Fail fail) {
    var spelling = said.spelling();
    return fail.event()
        .id()
        .map(id ->
            spelling.command("example", "--id=" + id)
                + " · or propose: "
                + spelling.command("example", "--id=" + id, "--propose", "--reason=\"<why>\""))
        .orElseGet(() -> spelling.command("run", "--only=" + Text.quoted(fail.id())));
  }

  /**
   * {@code searched 31m · 2.1M tries · 1,204 of 3,977 branches in com/example · seed 0x5eed ·
   * nothing found}.
   */
  static String said(Searched searched, Fuzz.Plan plan) {
    var parts = new ArrayList<String>();
    parts.add("searched " + Live.elapsed(searched.elapsed));
    parts.add(Live.count(searched.tries) + " " + (searched.tries == 1 ? "try" : "tries"));
    if (searched.reached.isPresent() && searched.loaded.filter(loaded -> loaded > 0).isPresent()) {
      parts.add(
          Text.thousands(searched.reached.get())
              + " of "
              + Text.thousands(searched.loaded.get())
              + " branches in "
              + plan.cover().replaceAll("/$", "").replace("/,", ", "));
    }
    parts.add("seed " + plan.seedShown());
    parts.add(foundSaid(searched));
    int already = searched.already.size();
    if (already > 0) {
      parts.add(already + (already == 1 ? " property" : " properties") + " already failing");
    }
    return String.join(" · ", parts);
  }

  /**
   * What the search came to, as the summary says it: {@code found c657fb13a}, {@code found 2
   * counterexamples}, or {@code nothing found}; {@code nothing new found} where a property already
   * failed.
   */
  private static String foundSaid(Searched searched) {
    if (searched.found.size() > 1) {
      return "found " + searched.found.size() + " counterexamples";
    }
    if (!searched.found.isEmpty()) {
      var found = searched.found.get(0);
      return found
          .counterexample()
          .map(id -> "found " + id)
          .orElse("found a counterexample of " + found.property());
    }
    var nothing = searched.already.isEmpty() ? "nothing found" : "nothing new found";
    return searched.stopped ? "stopped with Ctrl-C, " + nothing : nothing;
  }
}
