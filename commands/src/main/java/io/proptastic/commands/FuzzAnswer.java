package io.proptastic.commands;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * What {@code fuzz} says of a search, as proptastic-rs's {@code fuzz.rs} says it: the report filled
 * from it, and the human answer, a counterexample's card and what to run next, the notes, then the
 * line that says what was searched.
 *
 * @param said how the answer is written
 * @param again the options that search again as this search did, its seed first (decision 169)
 */
record FuzzAnswer(Run.Said said, List<String> again) {
  /** {@code AMBER}, the colour of a note's {@code !}. */
  private static final String AMBER = "33";

  private static final String ROUNDS = "host rounds, not coverage-guided: ";

  /** The run's report, from what the search did: what was searched, and what it found. */
  static void fill(Report report, Searched searched, Fuzz.Plan plan, Path cwd) {
    report.ran = searched.ran;
    report.chosen.addAll(plan.chosen().stream().map(each -> each.property().id()).toList());
    report.durationMs = searched.elapsed.toMillis();
    report.warnings.addAll(searched.notes);
    report.fuzz = Optional.of(json(searched, plan, cwd));
    searched.found.ifPresent(
        found ->
            plan.chosen().stream()
                .filter(each -> each.property().id().equals(found.property()))
                .findFirst()
                .flatMap(each -> Event.read(each.module().files(), found.property()))
                .filter(Event.Failed.class::isInstance)
                .ifPresent(event -> report.sort(found.property(), Optional.of(event))));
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
            "hangs", shown(searched.hangs, cwd),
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
    for (var fail : report.failed) {
      out.append(card(fail));
    }
    boolean color = said.color();
    for (var note : searched.notes) {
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
        .map(
            id ->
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
    parts.add(
        searched
            .found
            .map(
                found ->
                    found
                        .counterexample()
                        .map(id -> "found " + id)
                        .orElse("found a counterexample of " + found.property()))
            .orElse(searched.stopped ? "stopped with Ctrl-C, nothing found" : "nothing found"));
    return String.join(" · ", parts);
  }
}
