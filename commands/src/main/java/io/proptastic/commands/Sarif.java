package io.proptastic.commands;

import static io.proptastic.commands.Values.at;
import static io.proptastic.commands.Values.text;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * The report as SARIF 2.1.0, for a code host to show each counterexample at its {@code forAll}: a
 * result for each failed property, its counterexample's id its fingerprint, so a host tells the
 * same failure from a new one across runs.
 */
final class Sarif {
  private Sarif() {}

  static final String SCHEMA = "https://json.schemastore.org/sarif-2.1.0.json";
  static final String RULE = "proptastic/counterexample";
  static final String NO_COUNTEREXAMPLE = "proptastic/no-counterexample";
  static final String FINGERPRINT = "proptasticId/v1";

  /** The source roots a manifest's {@code at} is under, within a source set. */
  private static final List<String> LANGUAGES = List.of("java", "kotlin", "groovy");

  /** {@code report}, a {@code proptastic.report/v1} document, as SARIF. */
  static Map<String, Object> document(Object report) {
    var project = Path.of(Values.string(at(report, "project")).orElse("."));
    var base = repository(project);
    var results =
        Values.list(at(report, "properties")).stream()
            .filter(property -> text(at(property, "verdict")).equals("failed"))
            .map(property -> result(property, project, base))
            .toList();
    var run = new LinkedHashMap<String, Object>();
    boolean ended =
        Values.list(at(report, "properties")).stream()
            .anyMatch(property -> inconclusive(at(property, "event")));
    run.put("tool", JsonOut.object("driver", driver(report, ended)));
    run.put(
        "originalUriBaseIds",
        JsonOut.object("%SRCROOT%", JsonOut.object("uri", directoryUri(base))));
    run.put("results", results);
    var document = new LinkedHashMap<String, Object>();
    document.put("$schema", SCHEMA);
    document.put("version", "2.1.0");
    document.put("runs", List.of(run));
    return document;
  }

  /** The repository {@code project} is in, the nearest directory with {@code .git}; else itself. */
  private static Path repository(Path project) {
    for (var dir = project; dir != null; dir = dir.getParent()) {
      if (Files.exists(dir.resolve(".git"))) {
        return dir;
      }
    }
    return project;
  }

  /** Whether {@code event} is of a property that failed with no counterexample (decision 218). */
  static boolean inconclusive(@Nullable Object event) {
    return Values.string(at(event, "reason")).filter("property-inconclusive"::equals).isPresent();
  }

  /** The rule for a failure with no counterexample, listed when a run has one. */
  private static Map<String, Object> noCounterexample() {
    var rule = new LinkedHashMap<String, Object>();
    rule.put("id", NO_COUNTEREXAMPLE);
    rule.put(
        "shortDescription", JsonOut.object("text", "A property failed with no counterexample."));
    rule.put(
        "fullDescription",
        JsonOut.object(
            "text",
            "The property failed though no input broke its check: its tries were mostly thrown"
                + " away, or never reached a case it has to check. Its message says which, and what"
                + " to change."));
    rule.put("defaultConfiguration", JsonOut.object("level", "error"));
    rule.put("properties", JsonOut.object("tags", List.of("property-based-testing", "tests")));
    return rule;
  }

  private static Map<String, Object> driver(Object report, boolean ended) {
    var rule = new LinkedHashMap<String, Object>();
    rule.put("id", RULE);
    rule.put("shortDescription", JsonOut.object("text", "A property has a counterexample."));
    rule.put(
        "fullDescription",
        JsonOut.object(
            "text",
            "proptastic found an input the property fails on. Fix the code, or the property if the"
                + " property is wrong; pin the input with its pin line, so it stays checked."));
    rule.put("defaultConfiguration", JsonOut.object("level", "error"));
    rule.put("properties", JsonOut.object("tags", List.of("property-based-testing", "tests")));
    var driver = new LinkedHashMap<String, Object>();
    driver.put("name", "proptastic");
    driver.put("version", Values.plain(at(at(report, "tool"), "version")));
    driver.put("informationUri", "https://github.com/proptastic/proptastic");
    driver.put("rules", ended ? List.of(rule, noCounterexample()) : List.of(rule));
    return driver;
  }

  /** A failed property as a result, at its {@code forAll} where the manifest says where. */
  private static Map<String, @Nullable Object> result(
      @Nullable Object property, Path project, Path base) {
    var event = at(property, "event");
    var id = Values.string(at(event, "id")).orElse(text(at(property, "id")));
    var properties = new LinkedHashMap<String, @Nullable Object>();
    properties.put("property", at(property, "id"));
    properties.put("counterexample", at(event, "id"));
    properties.put("seed", at(event, "seed"));
    var entry = new LinkedHashMap<String, @Nullable Object>();
    boolean ended = inconclusive(event);
    entry.put("ruleId", ended ? NO_COUNTEREXAMPLE : RULE);
    entry.put("ruleIndex", ended ? 1 : 0);
    entry.put("level", "error");
    entry.put("message", JsonOut.object("text", said(property, event)));
    entry.put("partialFingerprints", JsonOut.object(FINGERPRINT, id));
    entry.put("properties", properties);
    Values.object(at(property, "at"))
        .ifPresent(
            place -> entry.put("locations", List.of(location(place, property, project, base))));
    return entry;
  }

  private static String said(@Nullable Object property, @Nullable Object event) {
    var name = Values.named(property);
    if (inconclusive(event)) {
      return name + " failed with no counterexample: " + text(at(event, "rendered"));
    }
    var example = Values.whole(at(event, "example"));
    var said =
        new StringBuilder(
            example.isPresent()
                ? name + " failed on its example " + example.get()
                : name
                    + " has a counterexample: "
                    + text(at(at(event, "counterexample"), "text")).replace("\n", "; "));
    Values.string(at(event, "assertion"))
        .filter(message -> !message.isEmpty())
        .ifPresent(message -> said.append(". ").append(message));
    Values.string(at(event, "pin")).ifPresent(pin -> said.append(". Pin it: ").append(pin));
    Values.string(at(event, "rerun")).ifPresent(rerun -> said.append(". Rerun: ").append(rerun));
    return said.toString();
  }

  private static Map<String, @Nullable Object> location(
      Map<?, ?> place, @Nullable Object property, Path project, Path base) {
    var named = Values.string(at(property, "module")).orElse(".");
    var module = named.equals(".") ? project : project.resolve(named);
    var file = source(module, text(place.get("path")));
    var relative = file.startsWith(base) ? base.relativize(file) : file;
    var artifact = new LinkedHashMap<String, Object>();
    artifact.put("uri", relative.toString().replace('\\', '/'));
    artifact.put("uriBaseId", "%SRCROOT%");
    var line = Values.plain(place.get("line"));
    var physical = new LinkedHashMap<String, @Nullable Object>();
    physical.put("artifactLocation", artifact);
    var region = new LinkedHashMap<String, @Nullable Object>();
    region.put("startLine", line);
    physical.put("region", region);
    return JsonOut.object("physicalLocation", physical);
  }

  /** The file {@code path} names under its source root, in {@code module}'s source sets. */
  private static Path source(Path module, String path) {
    try (Stream<Path> sets = Files.list(module.resolve("src"))) {
      return sets.flatMap(
              set -> LANGUAGES.stream().map(language -> set.resolve(language).resolve(path)))
          .filter(Files::isRegularFile)
          .sorted()
          .findFirst()
          .orElse(module.resolve(path));
    } catch (IOException e) {
      return module.resolve(path);
    }
  }

  /** {@code file:///code/shop/}: a directory as a URI, ending in {@code /}, as a base must. */
  private static String directoryUri(Path dir) {
    var path = dir.toString().replace('\\', '/');
    path = path.startsWith("/") ? path : "/" + path;
    return "file://" + (path.endsWith("/") ? path : path + "/");
  }
}
