package io.proptastic;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What a spec's config and modules beside where its graph goes declare, as TLC would check it: the
 * config's constants as written, their values, the model values they name and its invariants, and
 * the modules' text without comments. Only what's declared is read, so it holds for any spec.
 *
 * @param name the spec, {@code Reserve}
 * @param directory where its module, config and graph are
 * @param config the config as written, or nothing when there's none
 * @param module the spec's own module as written, or nothing when there's none
 * @param sources the spec's module and each it extends beside it, without comments
 */
record SpecConfig(String name, Path directory, String config, String module, String sources) {
  private static final Pattern SECTION =
      Pattern.compile(
          "\\b(?<keyword>CONSTANTS?|INIT|NEXT|SPECIFICATION|INVARIANTS?|PROPERTY|PROPERTIES"
              + "|CONSTRAINTS?|ACTION_CONSTRAINTS?|SYMMETRY|VIEW|ALIAS|CHECK_DEADLOCK"
              + "|POSTCONDITION)\\b");

  /** {@code Limit = 100} or {@code Orders = {A, B, C}} in a config's constants. */
  private static final Pattern ASSIGNED =
      Pattern.compile("(?<name>\\w+)\\s*=\\s*(?<value>\\{[^}]*\\}|[^\\s{}]+)");

  private static final Pattern WORD = Pattern.compile("(?<word>[A-Za-z_]\\w*)");
  private static final Pattern LINE_COMMENT = Pattern.compile("\\\\\\*[^\\n]*");
  private static final Pattern BLOCK_COMMENT = Pattern.compile("\\(\\*.*?\\*\\)", Pattern.DOTALL);
  private static final Pattern DECLARED =
      Pattern.compile("\\bVARIABLES?\\b(?<names>(?:\\s*\\w+\\s*,)*\\s*\\w+)");

  /** Spec {@code name}'s files beside {@code graph}, whether or not the graph is there. */
  static SpecConfig beside(String name, Path graph) {
    var directory = Objects.requireNonNull(graph.toAbsolutePath().getParent(), "a directory");
    var config = directory.resolve(name + ".cfg");
    var modules = ModelVersion.modules(directory, name, new LinkedHashSet<>());
    if (!Files.exists(config) || modules.isEmpty()) {
      return new SpecConfig(name, directory, "", "", "");
    }
    var sources = new StringBuilder();
    modules.forEach(module -> sources.append(uncommented(read(module))).append('\n'));
    return new SpecConfig(
        name, directory, read(config), read(directory.resolve(name + ".tla")), sources.toString());
  }

  /** Whether the spec's module and config are both there. */
  boolean found() {
    return !config.isEmpty() && !module.isEmpty();
  }

  /** The config's constants as written, after {@code CONSTANTS}. */
  String constants() {
    return sections().getOrDefault("CONSTANT", "");
  }

  /** The invariants the config names. */
  List<String> invariants() {
    return words(sections().getOrDefault("INVARIANT", ""));
  }

  /** Each constant the config sets, and its value as written, on one line. */
  Map<String, String> values() {
    var out = new LinkedHashMap<String, String>();
    var found = ASSIGNED.matcher(constants());
    while (found.find()) {
      out.put(found.group("name"), found.group("value").replaceAll("\\s+", " "));
    }
    return out;
  }

  /** The model values the constants declare: names in their values that aren't constants. */
  Set<String> modelValues() {
    var declared = values().keySet();
    var out = new LinkedHashSet<String>();
    var found = ASSIGNED.matcher(constants());
    while (found.find()) {
      for (var word : words(found.group("value"))) {
        if (!declared.contains(word) && !word.equals("TRUE") && !word.equals("FALSE")) {
          out.add(word);
        }
      }
    }
    return out;
  }

  /** The variables the modules declare, in the order they do. */
  Set<String> variables() {
    var out = new LinkedHashSet<String>();
    var declared = DECLARED.matcher(sources);
    while (declared.find()) {
      out.addAll(words(declared.group("names")));
    }
    return out;
  }

  /** The config's sections, each keyword's text after it; plurals under their singular. */
  private Map<String, String> sections() {
    var text = uncommented(config);
    var out = new LinkedHashMap<String, String>();
    var found = SECTION.matcher(text);
    if (!found.find()) {
      return out;
    }
    while (true) {
      var keyword = singular(found.group("keyword"));
      int from = found.end();
      boolean more = found.find();
      out.merge(
          keyword, text.substring(from, more ? found.start() : text.length()), String::concat);
      if (!more) {
        return out;
      }
    }
  }

  /** {@code CONSTANTS} as {@code CONSTANT}: a config may say either. */
  private static String singular(String keyword) {
    return switch (keyword) {
      case "CONSTANTS" -> "CONSTANT";
      case "INVARIANTS" -> "INVARIANT";
      case "PROPERTIES" -> "PROPERTY";
      case "CONSTRAINTS" -> "CONSTRAINT";
      case "ACTION_CONSTRAINTS" -> "ACTION_CONSTRAINT";
      default -> keyword;
    };
  }

  /** The config's lines that give its constants and model values to a module of proptastic's. */
  String constantsConfig() {
    var out = new StringBuilder();
    if (!constants().isBlank()) {
      out.append("CONSTANTS").append(constants()).append('\n');
    }
    var models = modelValues();
    if (!models.isEmpty()) {
      out.append("CONSTANTS\n");
      models.forEach(
          value -> out.append("    ").append(value).append(" = ").append(value).append('\n'));
    }
    return out.toString();
  }

  static List<String> words(String text) {
    var out = new ArrayList<String>();
    var found = WORD.matcher(text);
    while (found.find()) {
      out.add(found.group("word"));
    }
    return out;
  }

  static String uncommented(String source) {
    return LINE_COMMENT.matcher(BLOCK_COMMENT.matcher(source).replaceAll(" ")).replaceAll("");
  }

  private static String read(Path file) {
    try {
      return Files.readString(file, StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
