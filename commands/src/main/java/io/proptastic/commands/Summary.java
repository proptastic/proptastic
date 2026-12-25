package io.proptastic.commands;

import io.proptastic.core.HowSure;
import io.proptastic.core.Plain;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * {@code run}'s summary, in mutastic's shape, as the CLI writes it: each property that passed, a
 * line each; a card for each that failed, with proptastic's own report as the library printed it;
 * the {@code Next:} line, the command that runs the first failure again; then the facts, aligned on
 * their names.
 *
 * @param color whether it's in colour
 * @param concise whether it leaves out the line for each pass
 * @param spelling how a command it offers is written
 */
public record Summary(boolean color, boolean concise, Spelling spelling) {
  /** How a property failed when no input broke its check (decision 218). */
  static final String NO_COUNTEREXAMPLE = "failed with no counterexample";

  /** The summary of {@code report}. */
  public String render(Report report) {
    var out = new StringBuilder();
    if (!concise && !report.passed.isEmpty()) {
      out.append(passes(report)).append('\n');
    }
    if (report.failures() > 0) {
      out.append(failures(report));
    }
    return out.append(facts(report)).append(notes(report)).toString();
  }

  /** What's worth knowing under the facts, each set apart by a blank line. */
  private static String notes(Report report) {
    var out = new StringBuilder();
    for (var overridden : report.overridden) {
      out.append("\n ! ").append(overridden.said()).append('\n');
    }
    for (var warning : report.warnings) {
      out.append("\n ! ").append(warning).append('\n');
    }
    for (var incomplete : incomplete(report)) {
      out.append("\n ! ").append(incomplete).append('\n');
    }
    if (!report.missing.isEmpty()) {
      out.append('\n').append(missing(report.missing)).append('\n');
    }
    if (!report.added.isEmpty()) {
      out.append('\n').append(added(report.added)).append('\n');
    }
    report
        .registered
        .filter(count -> count > 0)
        .ifPresent(count -> out.append('\n').append(registered(count)).append('\n'));
    return out.toString();
  }

  private String failures(Report report) {
    var name = " Failed ";
    var out = new StringBuilder(name + Text.RULE.repeat(Text.RULE_WIDTH - name.length()) + "\n\n");
    for (var fail : report.failed) {
      out.append(card(fail)).append('\n');
    }
    for (var ended : report.inconclusive) {
      out.append(card(ended)).append('\n');
    }
    var next =
        report.failed.isEmpty() ? rerun(report.inconclusive.get(0)) : rerun(report.failed.get(0));
    out.append(' ').append(Text.paint(color, Text.BLUE, "Next:")).append(' ').append(next);
    return out.append("\n\n").toString();
  }

  /** A line for each pass: its name, its tries and the seed. */
  private String passes(Report report) {
    int width =
        report.passed.stream().mapToInt(pass -> length(property(pass.event()))).max().orElse(0);
    var out = new StringBuilder();
    for (var pass : report.passed) {
      var passed = pass.event();
      var name = property(passed);
      var said = said(passed);
      out.append(' ')
          .append(Text.paint(color, Text.GREEN, Text.PASS))
          .append(' ')
          .append(name)
          .append(" ".repeat(width - length(name)))
          .append("  ")
          .append(String.join(" · ", said))
          .append('\n');
    }
    return out.toString();
  }

  /** A failure's card: what failed and how, the check's own message, then proptastic's report. */
  private String card(Report.Fail fail) {
    var failed = fail.event();
    var flaky = failed.flaky() ? " · flaky: it passed when run again" : "";
    var out =
        new StringBuilder("  ")
            .append(Text.paint(color, Text.RED, Text.FAIL))
            .append(' ')
            .append(Text.paint(color, Text.BOLD, property(failed)))
            .append("  ")
            .append(what(failed))
            .append(flaky)
            .append('\n');
    failed
        .assertion()
        .filter(said -> !said.isEmpty())
        .ifPresent(said -> out.append(Text.indented(said)).append('\n'));
    if (failed.rendered().isEmpty()) {
      out.append("    rerun: ").append(rerun(fail)).append('\n');
    } else {
      out.append(Text.indented(failed.rendered()));
    }
    return out.toString();
  }

  /**
   * A card for a failure with no counterexample: what failed, its whole message, and its rerun line
   * where the message has none, as one that gave up doesn't.
   */
  private String card(Report.Inconclusive ended) {
    var said = ended.event().rendered();
    var rerun =
        ended
            .event()
            .rerun()
            .filter(line -> !said.contains(line))
            .map(line -> "\n    rerun: " + line + "\n")
            .orElse("");
    return "  "
        + Text.paint(color, Text.RED, Text.FAIL)
        + " "
        + Text.paint(color, Text.BOLD, property(ended.event()))
        + "  "
        + NO_COUNTEREXAMPLE
        + "\n"
        + Text.indented(said)
        + rerun;
  }

  private String what(Event.Failed failed) {
    if (failed.example().isPresent()) {
      return "example " + failed.example().get() + " failed";
    }
    return failed
        .id()
        .map(id -> "counterexample " + Text.paint(color, Text.CYAN, id))
        .orElse("failed");
  }

  /**
   * The command that runs a failure again: its own {@code rerun:} line, as the library wrote it;
   * else by its id alone, as a chain that fixes its seed has none.
   */
  private String rerun(Report.Fail fail) {
    return fail.event().rerun().orElseGet(() -> only(fail.id()));
  }

  private String rerun(Report.Inconclusive ended) {
    return ended.event().rerun().orElseGet(() -> only(ended.id()));
  }

  /** The command that runs the property {@code id} alone. */
  String only(String id) {
    return spelling.command("run", "--only=" + Text.quoted(id));
  }

  /** The facts, their names aligned on the right: the properties counted, and the command. */
  private String facts(Report report) {
    var facts = new ArrayList<Map.Entry<String, String>>();
    facts.add(Map.entry("Properties", counts(report)));
    facts.add(Map.entry("Ran", report.ran));
    if (!report.reports.isEmpty()) {
      facts.add(Map.entry("Reports", String.join(" · ", report.reports)));
    }
    int width = facts.stream().mapToInt(fact -> fact.getKey().length()).max().orElse(0);
    var out = new StringBuilder();
    for (var fact : facts) {
      var name = fact.getKey();
      out.append(' ').append(" ".repeat(width - name.length())).append(name);
      out.append("  ").append(fact.getValue()).append('\n');
    }
    return out.toString();
  }

  /** {@code ✓ 4 passed · ✗ 1 failed (5)}, or {@code none ran}. */
  private String counts(Report report) {
    var counts = new ArrayList<String>();
    if (!report.passed.isEmpty()) {
      var glyph = Text.paint(color, Text.GREEN, Text.PASS);
      counts.add(glyph + " " + Text.thousands(report.passed.size()) + " passed");
    }
    if (report.failures() > 0) {
      var glyph = Text.paint(color, Text.RED, Text.FAIL);
      counts.add(glyph + " " + Text.thousands(report.failures()) + " failed");
    }
    long total = report.passed.size() + (long) report.failures();
    return counts.isEmpty()
        ? "none ran"
        : String.join(" · ", counts) + " (" + Text.thousands(total) + ")";
  }

  /** The properties chosen that wrote no event, though the build passed: gone, or renamed. */
  static String missing(List<String> ids) {
    boolean one = ids.size() == 1;
    return " ! didn't run: "
        + Text.listed(ids)
        + ". The manifest has "
        + (one ? "it" : "them")
        + ", but the build ran no test by "
        + (one ? "that name" : "those names")
        + ": if "
        + (one ? "it's" : "they're")
        + " gone or renamed, delete the manifest, properties.json, and run again to register the"
        + " properties afresh.";
  }

  /** What a pass's line says of it: its tries, its discards, its seed and its labels untold. */
  private static List<String> said(Event.Passed passed) {
    var said = new ArrayList<String>();
    said.add(Text.counted(passed.tries(), "try", "tries"));
    if (passed.discarded() > 0) {
      said.add(Text.thousands(passed.discarded()) + " discarded");
    }
    said.add("seed " + passed.seed());
    if (!passed.incomplete().isEmpty()) {
      said.add("incomplete: " + labels(passed.incomplete()));
    }
    return said;
  }

  /** {@code "one in eleven", "two"}: the labels, quoted as a failure quotes them. */
  private static String labels(List<Event.Incomplete> labels) {
    return String.join(", ", labels.stream().map(label -> '"' + label.label() + '"').toList());
  }

  /**
   * A line for each {@code require} label a pass couldn't tell at the cap (decision 107): {@code
   * incomplete: A#b's "one in eleven" in 581 of 6,400 tries (9.08%), needs 10%: neither way yet; a
   * call needs 1 in 1,000,000,000}.
   */
  static List<String> incomplete(Report report) {
    var lines = new ArrayList<String>();
    for (var pass : report.passed) {
      for (var label : pass.event().incomplete()) {
        lines.add(
            Plain.format(
                "incomplete: %s's \"%s\" in %s of %s (%s%%), needs %s%%: %s",
                property(pass.event()),
                label.label(),
                Text.thousands(label.held()),
                Text.counted(label.tries(), "try", "tries"),
                HowSure.exact((double) label.held() / label.tries()),
                HowSure.exact(label.needs() / 100),
                HowSure.leaning(label.leans(), label.chance(), label.certainty())));
      }
    }
    return lines;
  }

  /** The properties a later run registered: {@code registered 1 new property: SortTest#sorts()}. */
  static String added(List<String> ids) {
    return "registered "
        + Text.counted(ids.size(), "new property", "new properties")
        + ": "
        + String.join(", ", ids);
  }

  /** On a first run: {@code registered 3 properties; later runs run only those}. */
  static String registered(long count) {
    return "registered "
        + Text.counted(count, "property", "properties")
        + "; later runs run only those";
  }

  private static String property(Event event) {
    return event.stamp().map(Event.Stamp::property).orElse("");
  }

  /** How many characters {@code text} has, as a column counts them. */
  private static int length(String text) {
    return text.codePointCount(0, text.length());
  }
}
