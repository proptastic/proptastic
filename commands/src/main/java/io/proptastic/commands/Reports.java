package io.proptastic.commands;

import io.proptastic.core.Json;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;

/**
 * proptastic's own report of a run, beside the build's test report: {@code report.json}, {@code
 * proptastic.report/v1}, and the pages made from it, {@code index.html} and {@code report.sarif},
 * each into {@code report/} in proptastic's directory unless a path follows the kind. A report that
 * can't be written is a warning, never a failed run.
 */
public final class Reports {
  private Reports() {}

  /**
   * The directory a report goes into, in proptastic's directory, unless a path follows its kind.
   */
  public static final String DIR = "report";

  /** The schema {@code report.json} names. */
  public static final String SCHEMA = "proptastic.report/v1";

  /** A report asked for: its kind, and where it goes when a path followed it. */
  public record Asked(String kind, Optional<Path> path) {}

  /**
   * What the report is built from beyond the run's report: the command and its options, the
   * properties the manifests have after the run, proptastic's directory of the project, where the
   * command runs, and the tool's name and version.
   */
  public record Sources(
      String command,
      Options options,
      List<Module.Known> after,
      Path files,
      Path cwd,
      String version) {}

  /**
   * The reports {@code options} ask for: by default the JSON and the HTML; none with {@code none}.
   */
  public static List<Asked> asked(Options options) {
    var given = options.values("report");
    if (given.isEmpty()) {
      return List.of(new Asked("json", Optional.empty()), new Asked("html", Optional.empty()));
    }
    var reports = new ArrayList<Asked>();
    for (var value : given) {
      int colon = value.indexOf(':');
      var kind = colon < 0 ? value : value.substring(0, colon);
      var path =
          colon < 0 ? Optional.<Path>empty() : Optional.of(Path.of(value.substring(colon + 1)));
      if (kind.equals("none")) {
        return List.of();
      }
      if (!List.of("json", "html", "sarif").contains(kind)) {
        throw Failure.Code.OPTION_VALUE.with(
            "--report takes json, html, sarif or none, not " + kind);
      }
      reports.add(new Asked(kind, path));
    }
    return reports;
  }

  private static String fileName(String kind) {
    return switch (kind) {
      case "html" -> "index.html";
      case "sarif" -> "report.sarif";
      default -> "report.json";
    };
  }

  /** Writes each report {@code reports} asks for, of {@code report}, which exited {@code exit}. */
  public static void write(List<Asked> reports, Report report, Sources sources, int exit) {
    if (reports.isEmpty()) {
      return;
    }
    var jsonFile =
        reports.stream()
            .filter(asked -> asked.kind().equals("json"))
            .findFirst()
            .map(asked -> place(asked, sources))
            .orElseGet(() -> sources.files().resolve(DIR).resolve("report.json"));
    var value = json(report, sources, exit, previous(jsonFile));
    for (var asked : reports) {
      written(place(asked, sources), text(asked.kind(), value), report, sources.cwd());
    }
  }

  private static String text(String kind, Map<String, Object> value) {
    return switch (kind) {
      case "html" -> Html.page(value);
      case "sarif" -> JsonOut.pretty(Sarif.document(value)) + "\n";
      default -> JsonOut.pretty(value) + "\n";
    };
  }

  /** Writes {@code text} to {@code file}, said on the report, or a warning when it can't be. */
  private static void written(Path file, String text, Report report, Path cwd) {
    try {
      var parent = file.toAbsolutePath().getParent();
      if (parent != null) {
        Files.createDirectories(parent);
      }
      Files.writeString(file, text, StandardCharsets.UTF_8);
      report.reports.add(shown(file, cwd));
    } catch (IOException e) {
      report.warnings.add("couldn't write the report " + file + ": " + e.getMessage());
    }
  }

  private static Path place(Asked asked, Sources sources) {
    return asked
        .path()
        .map(path -> sources.cwd().resolve(path))
        .orElseGet(() -> sources.files().resolve(DIR).resolve(fileName(asked.kind())));
  }

  private static Optional<Object> previous(Path file) {
    try {
      return Optional.ofNullable(Json.read(Files.readString(file, StandardCharsets.UTF_8)));
    } catch (IOException | IllegalArgumentException e) {
      return Optional.empty();
    }
  }

  /** {@code report} as {@code proptastic.report/v1}, compared with the report it replaces. */
  static Map<String, Object> json(
      Report report, Sources sources, int exit, Optional<Object> previous) {
    var properties = properties(report, sources);
    var json = new LinkedHashMap<String, Object>();
    json.put("schema", SCHEMA);
    json.put("edition", "java");
    json.put("tool", JsonOut.object("name", "proptastic", "version", sources.version()));
    json.put("command", sources.command());
    json.put("project", report.project);
    json.put("host", report.host);
    json.put("ran", report.ran);
    json.put("started", report.started);
    json.put("durationMs", report.durationMs);
    json.put("exitCode", exit);
    json.put("asked", settings(sources.options()));
    json.put("totals", totals(report));
    json.put("overridden", report.overridden.stream().map(Overridden::event).toList());
    json.put("warnings", List.copyOf(report.warnings));
    json.put("changes", previous.map(before -> changes(properties, before)));
    json.put("fuzz", report.fuzz);
    json.put("properties", properties);
    return json;
  }

  private static Map<String, Object> totals(Report report) {
    var totals = new LinkedHashMap<String, Object>();
    totals.put("passed", report.passed.size());
    totals.put("failed", report.failures());
    totals.put("didntRun", report.missing.size());
    totals.put("added", report.added.size());
    totals.put("registered", report.registered);
    return totals;
  }

  /** The settings asked for, each as typed. */
  private static Map<String, Object> settings(Options options) {
    var asked = new LinkedHashMap<String, Object>();
    for (var option : List.of("seed", "tries", "profile")) {
      options.value(option).ifPresent(value -> asked.put(option, value));
    }
    asked.put("replay", options.flag("replay"));
    Replay.value(options).ifPresent(token -> asked.put("token", token));
    if (options.flag("no-shrink")) {
      asked.put("noShrink", true);
    }
    for (var option : List.of("only", "at", "skip")) {
      if (!options.values(option).isEmpty()) {
        asked.put(option, options.values(option));
      }
    }
    return asked;
  }

  /** Each property the run chose or registered, in order of id, with what's known of it. */
  private static List<Map<String, @Nullable Object>> properties(Report report, Sources sources) {
    var verdicts = new TreeMap<String, String>(JsonOut.BY_CODE_POINT);
    report.passed.forEach(pass -> verdicts.put(pass.id(), "passed"));
    report.failed.forEach(fail -> verdicts.put(fail.id(), "failed"));
    report.inconclusive.forEach(ended -> verdicts.put(ended.id(), "failed"));
    report.missing.forEach(id -> verdicts.put(id, "didntRun"));
    var properties = new ArrayList<Map<String, @Nullable Object>>();
    verdicts.forEach((id, verdict) -> properties.add(property(id, verdict, report, sources)));
    return properties;
  }

  private static Map<String, @Nullable Object> property(
      String id, String verdict, Report report, Sources sources) {
    var event = Optional.ofNullable(report.events.get(id)).map(Json::read);
    return sources.after().stream()
        .filter(each -> each.property().id().equals(id))
        .findFirst()
        .map(known -> known(known, verdict, event, Path.of(report.project)))
        .orElseGet(() -> unknown(id, verdict, event));
  }

  /** A property no manifest has now: its id, and what the run found. */
  private static Map<String, @Nullable Object> unknown(
      String id, String verdict, Optional<Object> event) {
    var unknown = JsonOut.object("id", id, "name", id, "module", ".", "task", null, "at", null);
    unknown.putAll(JsonOut.object("verdict", verdict, "event", event, "counterexample", null));
    unknown.put("corpus", 0);
    return unknown;
  }

  /** A property the manifests have: who it is and where, its verdict, and what's kept of it. */
  private static Map<String, @Nullable Object> known(
      Module.Known known, String verdict, Optional<Object> event, Path project) {
    var module = known.module();
    var property = known.property();
    var corpus = CorpusFiles.dir(module.dir().resolve(CorpusFiles.DIR), property.key());
    var named = JsonOut.object("id", property.id(), "name", Module.header(property));
    property.displayName().ifPresent(shown -> named.put("displayName", shown));
    named.putAll(
        JsonOut.object(
            "module", shown(module.dir(), project),
            "task", property.task(),
            "at", property.at().map(at -> JsonOut.object("path", at.path(), "line", at.line())),
            "verdict", verdict,
            "event", event,
            "counterexample", saved(module, property.id(), project),
            "corpus", Files.isDirectory(corpus) ? CorpusFiles.kept(corpus).entries().size() : 0));
    return named;
  }

  private static Optional<Map<String, @Nullable Object>> saved(
      Module module, String id, Path project) {
    try {
      return Counterexamples.read(module.files(), id)
          .map(
              saved -> JsonOut.object("id", saved.idFor(id), "file", shown(saved.file(), project)));
    } catch (Failure failure) {
      return Optional.empty();
    }
  }

  /** What changed since {@code previous}: the properties newly failing, and those fixed. */
  private static Map<String, @Nullable Object> changes(
      List<Map<String, @Nullable Object>> properties, Object previous) {
    var before = verdicts(previous);
    var newlyFailing = new ArrayList<String>();
    var fixed = new ArrayList<String>();
    for (var property : properties) {
      var id = Values.text(property.get("id"));
      var now = Values.text(property.get("verdict"));
      var was = before.get(id);
      if (now.equals("failed") && !"failed".equals(was)) {
        newlyFailing.add(id);
      } else if (now.equals("passed") && "failed".equals(was)) {
        fixed.add(id);
      }
    }
    return JsonOut.object("newlyFailing", newlyFailing, "fixed", fixed);
  }

  /** Each property's verdict in the report {@code previous}, by id. */
  private static Map<String, String> verdicts(Object previous) {
    var verdicts = new LinkedHashMap<String, String>();
    for (var property : Values.list(Values.at(previous, "properties"))) {
      var id = Values.string(Values.at(property, "id"));
      var verdict = Values.string(Values.at(property, "verdict"));
      if (id.isPresent() && verdict.isPresent()) {
        verdicts.put(id.get(), verdict.get());
      }
    }
    return verdicts;
  }

  /** {@code path} as typed from {@code here}: relative within it, {@code .} for it, else whole. */
  static String shown(Path path, Path here) {
    var resolved = canonical(path);
    var base = canonical(here);
    if (resolved.equals(base)) {
      return ".";
    }
    return resolved.startsWith(base) ? base.relativize(resolved).toString() : resolved.toString();
  }

  /** {@code path} with its nearest directory that exists resolved, and the rest as it is. */
  private static Path canonical(Path path) {
    for (var base = path; base != null; base = base.getParent()) {
      try {
        return base.toRealPath().resolve(base.relativize(path));
      } catch (IOException e) {
        // not there: the directory above it, then
      }
    }
    return path;
  }
}
