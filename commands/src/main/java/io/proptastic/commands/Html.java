package io.proptastic.commands;

import static io.proptastic.commands.Values.at;
import static io.proptastic.commands.Values.shown;
import static io.proptastic.commands.Values.text;

import io.proptastic.core.Plain;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * The report's page, {@code index.html}, made from {@code report.json}'s document as the CLI makes
 * it: the facts, what's worth knowing, then a card for each property, the failures first, in
 * mutastic's palette with the family's typefaces embedded, so it works offline.
 */
final class Html {
  private Html() {}

  private static final String FONTS = resource("fonts.css");
  private static final String STYLE = resource("style.css");

  /** A card's rows: each a name, and its value as HTML. */
  private record Row(String name, String value) {}

  /** The page for {@code report}, a {@code proptastic.report/v1} document. */
  static String page(Object report) {
    var properties = Values.list(at(report, "properties"));
    var body = new StringBuilder(facts(report)).append(notes(report));
    section(body, "Failed", properties.stream().filter(Html::failing).toList());
    section(body, "The rest", properties.stream().filter(property -> !failing(property)).toList());
    return Plain.format(
        "<!doctype html>\n<html lang=\"en\">\n<head>\n<meta charset=\"utf-8\">\n"
            + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n"
            + "<meta name=\"color-scheme\" content=\"light dark\">\n"
            + "<title>proptastic report</title>\n<style>\n%s</style>\n</head>\n<body>\n"
            + "<header><div class=\"wrap\"><span class=\"brand\">proptastic</span>"
            + "<span class=\"muted\">%s</span><span class=\"muted\">%s</span></div></header>\n"
            + "<main class=\"wrap\">\n%s</main>\n<footer class=\"wrap\">Written by proptastic %s"
            + " from the files the run left: report.json beside this page has all of it.</footer>\n"
            + "</body>\n</html>\n",
        FONTS + STYLE,
        escaped(text(at(report, "project"))),
        escaped(text(at(report, "started"))),
        body,
        escaped(text(at(at(report, "tool"), "version"))));
  }

  private static void section(StringBuilder body, String name, List<?> properties) {
    if (!properties.isEmpty()) {
      body.append("<h2>").append(name).append("</h2>\n");
      properties.forEach(property -> body.append(card(property)));
    }
  }

  private static boolean failing(@Nullable Object property) {
    return verdict(property).equals("failed");
  }

  private static String verdict(@Nullable Object property) {
    return text(at(property, "verdict"));
  }

  /** The run's facts: the counts, the command, its exit, how long, and what changed. */
  private static String facts(Object report) {
    var totals = at(report, "totals");
    var counts = new ArrayList<String>();
    counts.add(shown(at(totals, "passed")) + " passed");
    counts.add(shown(at(totals, "failed")) + " failed");
    if (Values.whole(at(totals, "didntRun")).orElse(0L) > 0) {
      counts.add(shown(at(totals, "didntRun")) + " didn't run");
    }
    if (Values.whole(at(totals, "added")).orElse(0L) > 0) {
      counts.add(shown(at(totals, "added")) + " newly registered");
    }
    var rows = new ArrayList<Row>();
    rows.add(new Row("Properties", escaped(String.join(" · ", counts))));
    rows.add(new Row("Ran", code(text(at(report, "ran")))));
    rows.add(new Row("Exit", shown(at(report, "exitCode"))));
    var seconds = Values.decimal(at(report, "durationMs")).orElse(0.0) / 1000.0;
    rows.add(new Row("Duration", fixed(seconds, 1) + "s"));
    Values.object(at(report, "changes"))
        .ifPresent(changes -> {
          rows.add(new Row("Newly failing", ids(changes.get("newlyFailing"))));
          rows.add(new Row("Fixed", ids(changes.get("fixed"))));
        });
    return "<dl class=\"facts\">" + rowsOf(rows) + "</dl>\n";
  }

  private static String ids(@Nullable Object listed) {
    var ids = Values.list(listed).stream().map(id -> code(text(id))).toList();
    return ids.isEmpty() ? "none" : String.join(", ", ids);
  }

  /** What the build overrode, and the warnings. */
  private static String notes(Object report) {
    var items = new ArrayList<String>();
    for (var overridden : Values.list(at(report, "overridden"))) {
      items.add(overridden(overridden));
    }
    for (var warning : Values.list(at(report, "warnings"))) {
      items.add(escaped(text(warning)));
    }
    if (items.isEmpty()) {
      return "";
    }
    var listed = new StringBuilder();
    items.forEach(item -> listed.append("<li>").append(item).append("</li>"));
    return "<h2>Worth knowing</h2>\n<ul>" + listed + "</ul>\n";
  }

  private static String overridden(@Nullable Object overridden) {
    var chain = text(at(overridden, "by")).equals("chain");
    return (chain ? "the property's chain fixes" : "the build sets")
        + " "
        + code("proptastic." + text(at(overridden, "setting")))
        + "="
        + code(text(at(overridden, "ran")))
        + ", which wins over "
        + code(text(at(overridden, "option")));
  }

  /** A card's rows, and what follows them: the input, tables, the library's report. */
  private record Card(List<Row> rows, StringBuilder extra) {
    void row(String name, String value) {
      rows.add(new Row(name, value));
    }
  }

  /** One property's card. */
  private static String card(@Nullable Object property) {
    var verdict = verdict(property);
    var event = at(property, "event");
    var card = identity(property);
    switch (verdict) {
      case "failed" -> {
        if (Sarif.inconclusive(event)) {
          Failed.inconclusive(event, property, card);
        } else {
          Failed.rows(event, property, card);
        }
      }
      case "passed" -> passed(event, card);
      default -> card.row("why", "the manifest has it, but the build ran no test by that name");
    }
    card.row("corpus", shown(at(property, "corpus")) + " inputs kept");
    return Plain.format(
        "<section class=\"%s\"><h3><span class=\"pill %s\">%s</span>%s</h3><dl>%s</dl>%s</section>\n",
        verdict.equals("failed") ? "card failing" : "card",
        verdict,
        verdict.equals("didntRun") ? "didn't run" : verdict,
        escaped(Values.named(property)),
        rowsOf(card.rows()),
        card.extra());
  }

  /** A card begun with who the property is and where. */
  private static Card identity(@Nullable Object property) {
    var card = new Card(new ArrayList<>(), new StringBuilder());
    card.row("id", code(text(at(property, "id"))));
    Values.object(at(property, "at"))
        .ifPresent(place ->
            card.row("forAll", code(text(place.get("path")) + ":" + shown(place.get("line")))));
    card.row("module", code(text(at(property, "module"))));
    Values.string(at(property, "task")).ifPresent(task -> card.row("task", code(task)));
    return card;
  }

  /** A failure's facts: what failed, the input, the message, the pin and rerun lines. */
  private static final class Failed {
    private Failed() {}

    static void rows(@Nullable Object event, @Nullable Object property, Card card) {
      var example = Values.whole(at(event, "example"));
      if (example.isPresent()) {
        card.row("failed on", "its example " + example.get());
      } else {
        Values.string(at(event, "id")).ifPresent(id -> card.row("counterexample", code(id)));
      }
      found(event).ifPresent(found -> card.row("found", found));
      note(event).ifPresent(note -> card.row("note", note));
      card.extra().append("<pre>").append(escaped(text(at(at(event, "counterexample"), "text"))));
      card.extra().append("</pre>");
      lines(event, property, card);
      Values.string(at(event, "rendered"))
          .filter(rendered -> !rendered.isEmpty())
          .ifPresent(rendered ->
              card.extra()
                  .append(
                      Plain.format(
                          "<details><summary>proptastic's report, as the test printed it"
                              + "</summary><pre>%s</pre></details>",
                          escaped(rendered))));
    }

    /** A failure with no counterexample: the tries before it, its message and how to rerun it. */
    static void inconclusive(@Nullable Object event, @Nullable Object property, Card card) {
      long tries = Values.whole(at(event, "tries")).orElse(0L);
      var seed = code(text(at(event, "seed")));
      card.row("failed", "with no counterexample");
      card.row("after", Text.counted(tries, "try", "tries") + ", seed " + seed);
      var said = escaped(text(at(event, "rendered")));
      card.extra().append("<pre>").append(said).append("</pre>");
      lines(event, property, card);
    }

    private static void lines(@Nullable Object event, @Nullable Object property, Card card) {
      Values.string(at(event, "assertion"))
          .filter(message -> !message.isEmpty())
          .ifPresent(message -> card.row("message", code(message)));
      var any =
          Values.list(at(event, "failsForAny")).stream().map(name -> code(text(name))).toList();
      if (!any.isEmpty()) {
        card.row("fails for any", String.join(", ", any));
      }
      Values.string(at(event, "pin")).ifPresent(pin -> card.row("pin it", code(pin)));
      Values.string(at(event, "rerun")).ifPresent(rerun -> card.row("rerun", code(rerun)));
      Values.string(at(at(property, "counterexample"), "file"))
          .ifPresent(saved -> card.row("saved in", code(saved)));
    }

    /** Whether it was flaky, and whether its input came from the corpus. */
    private static java.util.Optional<String> note(@Nullable Object event) {
      var flags = new ArrayList<String>();
      if (Boolean.TRUE.equals(at(event, "flaky"))) {
        flags.add("flaky: it passed when run again");
      }
      if (Boolean.TRUE.equals(at(event, "fromCorpus"))) {
        flags.add("from the corpus");
      }
      return flags.isEmpty()
          ? java.util.Optional.empty()
          : java.util.Optional.of(String.join(" · ", flags));
    }

    /** How a counterexample was found: after how many tries, or its saved one failing again. */
    private static java.util.Optional<String> found(@Nullable Object event) {
      var seed = code(text(at(event, "seed")));
      return Values.whole(at(event, "tries")).map(tries -> found(tries, seed));
    }

    private static String found(long tries, String seed) {
      if (tries == 0) {
        return "its saved counterexample failed again, seed " + seed;
      }
      return tries == 1 ? "after 1 try, seed " + seed : many(tries, seed);
    }

    private static String many(long tries, String seed) {
      return "after " + Text.thousands(tries) + " tries, seed " + seed;
    }
  }

  /** A pass's facts: the tries, the seed, how sure, the model and what classify counted. */
  private static void passed(@Nullable Object event, Card card) {
    var tries = Text.thousands(Values.whole(at(event, "tries")).orElse(0L));
    card.row("passed", tries + " tries, seed " + code(text(at(event, "seed"))));
    Values.object(at(event, "howSure")).ifPresent(sure -> card.row("how sure", howSure(sure)));
    Values.object(at(event, "model")).ifPresent(model -> card.row("followed", followed(model)));
    var outcomes = Values.list(at(event, "outcomes"));
    if (!outcomes.isEmpty()) {
      card.extra().append("<table><tr><th>outcome</th><th>tries</th><th>about</th></tr>");
      for (var outcome : outcomes) {
        card.extra()
            .append(
                Plain.format(
                    "<tr><td>%s</td><td class=\"n\">%s</td><td>%s</td></tr>",
                    escaped(text(at(outcome, "name"))),
                    shown(at(outcome, "count")),
                    escaped(text(at(outcome, "about")))));
      }
      card.extra().append("</table>");
    }
    statistics(event, card.extra());
  }

  private static String followed(Map<?, ?> model) {
    return escaped(text(model.get("kind")))
        + " "
        + code(text(model.get("name")))
        + " ("
        + escaped(Values.string(model.get("version")).orElse("no version"))
        + ")";
  }

  private static void statistics(@Nullable Object event, StringBuilder extra) {
    var counted = Values.object(at(event, "statistics")).orElse(Map.of());
    if (counted.isEmpty()) {
      return;
    }
    extra.append("<table><tr><th>classify</th><th>tries</th></tr>");
    counted.forEach((label, count) ->
        extra
            .append("<tr><td>")
            .append(escaped(String.valueOf(label)))
            .append("</td><td class=\"n\">")
            .append(shown(count))
            .append("</td></tr>"));
    extra.append("</table>");
  }

  /** The library's {@code how sure:} line, from the numbers its event keeps (decision 41). */
  private static String howSure(Map<?, ?> sure) {
    long passed = Values.whole(sure.get("passed")).orElse(0L);
    boolean tries = text(sure.get("unit")).equals("tries");
    var noun = passed == 1 ? (tries ? "try" : "run") : (tries ? "tries" : "runs");
    return "0 of "
        + Text.thousands(passed)
        + " "
        + noun
        + " failed, so under "
        + percent(Values.decimal(sure.get("bound")).orElse(1.0))
        + "% of "
        + (tries ? "inputs" : "runs")
        + " drawn this way fail it (95% confidence)";
  }

  /**
   * A share as a percentage, rounded up to two significant figures so "under" stays true, as the
   * library's {@code HowSure.percent} rounds it: 0.0295 is 3, 0.000299 is 0.03.
   */
  static String percent(double share) {
    double value = share * 100.0;
    if (value <= 0.0) {
      return "0";
    }
    double magnitude = Math.floor(Math.log10(value));
    double scale = Math.pow(10, 1.0 - magnitude);
    double rounded = Math.ceil(value * scale - 1e-9) / scale;
    var decimals = (int) Math.max(0, 1.0 - magnitude);
    var text = fixed(rounded, decimals);
    if (!text.contains(".")) {
      return text;
    }
    text = text.replaceAll("0+$", "");
    return text.endsWith(".") ? text.substring(0, text.length() - 1) : text;
  }

  /** {@code value} to {@code places} decimals, a tie to the even digit, as the CLI writes it. */
  static String fixed(double value, int places) {
    return new BigDecimal(value).setScale(places, RoundingMode.HALF_EVEN).toPlainString();
  }

  private static String rowsOf(List<Row> rows) {
    var out = new StringBuilder();
    rows.forEach(row ->
        out.append("<dt>")
            .append(row.name())
            .append("</dt><dd>")
            .append(row.value())
            .append("</dd>"));
    return out.toString();
  }

  private static String code(String text) {
    return "<code>" + escaped(text) + "</code>";
  }

  /** {@code text} with what HTML reads as markup escaped: from the code and the run, so data. */
  static String escaped(String text) {
    return text.replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;");
  }

  private static String resource(String name) {
    try (InputStream in = Objects.requireNonNull(Html.class.getResourceAsStream(name), name)) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
