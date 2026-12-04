package io.proptastic;

import io.proptastic.core.Plain;
import io.proptastic.core.Setting;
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
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The invariants a spec's config names, checked on a state the code reached that the spec doesn't
 * allow, so a failure says which it keeps and which it breaks: {@code keeps invariants Within,
 * Accounted}, or {@code breaks invariant Within: position <= Limit, with position = 110, Limit =
 * 100}. TLC evaluates them, run on a module that extends the spec, its only initial state the
 * code's, with the config's constants and model values as the spec was checked. Only what the
 * config declares is used, so it holds for any spec.
 */
final class Invariants {
  private static final Pattern SECTION =
      Pattern.compile(
          "\\b(?<keyword>CONSTANTS?|INIT|NEXT|SPECIFICATION|INVARIANTS?|PROPERTY|PROPERTIES"
              + "|CONSTRAINTS?|ACTION_CONSTRAINTS?|SYMMETRY|VIEW|ALIAS|CHECK_DEADLOCK"
              + "|POSTCONDITION)\\b");

  /** {@code Limit = 100} or {@code Orders = {A, B, C}} in a config's constants. */
  private static final Pattern ASSIGNED =
      Pattern.compile("(?<name>\\w+)\\s*=\\s*(?<value>\\{[^}]*\\}|[^\\s{}]+)");

  private static final Pattern WORD = Pattern.compile("(?<word>[A-Za-z_]\\w*)");
  private static final Pattern STRING = Pattern.compile("\"(?:[^\"\\\\]|\\\\.)*\"");
  private static final Pattern LINE_COMMENT = Pattern.compile("\\\\\\*[^\\n]*");
  private static final Pattern BLOCK_COMMENT = Pattern.compile("\\(\\*.*?\\*\\)", Pattern.DOTALL);
  private static final Pattern DECLARED =
      Pattern.compile("\\bVARIABLES?\\b(?<names>(?:\\s*\\w+\\s*,)*\\s*\\w+)");

  /** {@code <<"Within", TRUE>>}: what the module TLC checks prints of each invariant. */
  private static final Pattern PRINTED =
      Pattern.compile("^<<\"(?<name>\\w+)\", (?<value>TRUE|FALSE)>>$", Pattern.MULTILINE);

  /** The most a shown definition takes; a longer one shows only the values it names. */
  private static final int SHOWN = 60;

  private static final long SECONDS = 60;

  private final String name;
  private final Path directory;
  private final List<String> names;
  private final String constants;
  private final Map<String, String> values;
  private final Set<String> modelValues;
  private final String sources;

  private Invariants(String name, Path directory, String config, String sources) {
    this.name = name;
    this.directory = directory;
    var sections = sections(uncommented(config));
    this.names = words(sections.getOrDefault("INVARIANT", ""));
    this.constants = sections.getOrDefault("CONSTANT", "");
    this.values = assigned(constants);
    this.modelValues = modelValues(constants, values.keySet());
    this.sources = sources;
  }

  /**
   * What spec {@code name}'s config and modules beside {@code graph} declare; no invariants when
   * either isn't there.
   */
  static Invariants beside(String name, Path graph) {
    var directory = Objects.requireNonNull(graph.toAbsolutePath().getParent(), "a directory");
    var config = directory.resolve(name + ".cfg");
    var modules = ModelVersion.modules(directory, name, new LinkedHashSet<>());
    if (!Files.exists(config) || modules.isEmpty()) {
      return new Invariants(name, directory, "", "");
    }
    var sources = new StringBuilder();
    modules.forEach(module -> sources.append(uncommented(read(module))).append('\n'));
    return new Invariants(name, directory, read(config), sources.toString());
  }

  /**
   * The lines saying which invariants {@code state} keeps and breaks, given every variable the
   * spec's graph has and the step's {@code last}; none when the config names none, or in a mutant's
   * run, which nobody reads.
   */
  List<String> of(Map<String, ?> state, Set<String> variables, List<?> last) {
    if (names.isEmpty() || Setting.MUTANT.value() != null) {
      return List.of();
    }
    var needed = new LinkedHashSet<>(variables);
    if (!declaresLast()) {
      needed.remove("last");
    }
    var initial = initial(state, needed, last);
    var missing = new LinkedHashSet<>(needed);
    missing.removeAll(initial.keySet());
    if (!missing.isEmpty()) {
      return unchecked("the steps don't name " + String.join(", ", missing) + ", which TLC needs");
    }
    return evaluated(initial, state);
  }

  /** What TLC says of each invariant in the code's state, or why it couldn't say. */
  private List<String> evaluated(Map<String, Object> initial, Map<String, ?> state) {
    var tlc = Setting.TLC.value();
    if (tlc == null) {
      return unchecked("set " + Setting.TLC.env() + " to TLC's tla2tools.jar");
    }
    try {
      return said(checked(tlc, initial), state);
    } catch (IllegalArgumentException e) {
      return unchecked(String.valueOf(e.getMessage()));
    } catch (IOException | IllegalStateException e) {
      return unchecked("TLC said " + e.getMessage());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return unchecked("interrupted");
    }
  }

  /**
   * What TLC's initial state sets each of {@code needed} to: the state's, the step's {@code last}.
   */
  private static Map<String, Object> initial(
      Map<String, ?> state, Set<String> needed, List<?> last) {
    var out = new LinkedHashMap<String, Object>();
    for (var variable : needed) {
      var value = state.get(variable);
      if (value != null) {
        out.put(variable, value);
      } else if (variable.equals("last")) {
        out.put(variable, last);
      }
    }
    return out;
  }

  private List<String> unchecked(String why) {
    return List.of(Plain.format("  invariants %s not checked: %s", String.join(", ", names), why));
  }

  /** {@code breaks invariant Within: …} for each broken, then {@code keeps invariants …}. */
  private List<String> said(Map<String, Boolean> holds, Map<String, ?> state) {
    var out = new ArrayList<String>();
    var kept = new ArrayList<String>();
    for (var invariant : names) {
      if (Boolean.TRUE.equals(holds.get(invariant))) {
        kept.add(invariant);
      } else {
        out.add("  breaks  invariant " + invariant + explained(invariant, state));
      }
    }
    if (!kept.isEmpty()) {
      var plural = kept.size() == 1 ? "invariant " : "invariants ";
      out.add("  keeps   " + plural + String.join(", ", kept));
    }
    return out;
  }

  /**
   * {@code : position <= Limit, with position = 110, Limit = 100}: the invariant's definition, if
   * it's short, and the value of each variable and constant it names.
   */
  private String explained(String invariant, Map<String, ?> state) {
    var body = definition(invariant);
    if (body.isEmpty()) {
      return "";
    }
    var named = named(body.get(), state);
    var parts = new ArrayList<String>();
    if (body.get().length() <= SHOWN) {
      parts.add(body.get());
    }
    if (!named.isEmpty()) {
      parts.add(
          named.entrySet().stream()
              .map(entry -> entry.getKey() + " = " + entry.getValue())
              .collect(Collectors.joining(", ", "with ", "")));
    }
    return parts.isEmpty() ? "" : ": " + String.join(", ", parts);
  }

  /** Each variable and constant {@code body} names, outside its strings, with its value. */
  private Map<String, String> named(String body, Map<String, ?> state) {
    var named = new LinkedHashMap<String, String>();
    var words = WORD.matcher(STRING.matcher(body).replaceAll(""));
    while (words.find()) {
      var word = words.group("word");
      if (state.containsKey(word)) {
        named.putIfAbsent(word, Spec.plainly(state.get(word)));
      } else if (values.containsKey(word)) {
        named.putIfAbsent(word, values.get(word));
      }
    }
    return named;
  }

  /** {@code position <= Limit}: the body of {@code Within ==}, on one line. */
  private Optional<String> definition(String operator) {
    var lines = sources.split("\n", -1);
    var start = Pattern.compile("^" + Pattern.quote(operator) + "\\s*==(?<body>.*)$");
    for (int index = 0; index < lines.length; index++) {
      var defined = start.matcher(lines[index]);
      if (defined.matches()) {
        var body = new StringBuilder(defined.group("body"));
        for (int next = index + 1; next < lines.length && continues(lines[next]); next++) {
          body.append(' ').append(lines[next]);
        }
        return Optional.of(body.toString().strip().replaceAll("\\s+", " "));
      }
    }
    return Optional.empty();
  }

  /** Whether a line goes on with the definition above it: indented, or blank. */
  private static boolean continues(String line) {
    return line.isBlank() || Character.isWhitespace(line.charAt(0));
  }

  /** Whether the spec declares {@code last} itself, rather than the module proptastic writes. */
  private boolean declaresLast() {
    var declared = DECLARED.matcher(sources);
    while (declared.find()) {
      if (words(declared.group("names")).contains("last")) {
        return true;
      }
    }
    return false;
  }

  /** What TLC printed of each invariant, run with {@code state} as the only initial state. */
  private Map<String, Boolean> checked(String tlc, Map<String, Object> state)
      throws IOException, InterruptedException {
    var work = Files.createTempDirectory("proptastic-tlc");
    try {
      var module = name + "Holds";
      Files.writeString(work.resolve(module + ".tla"), module(module, state));
      Files.writeString(work.resolve(module + ".cfg"), config());
      return printed(run(tlc, work, module));
    } finally {
      deleted(work);
    }
  }

  /** The module: the spec extended, its initial state the code's, printing each invariant. */
  private String module(String module, Map<String, Object> state) {
    var text = new TlaText(modelValues);
    var out = new StringBuilder();
    out.append("---- MODULE ").append(module).append(" ----\n");
    out.append("\\* Written by proptastic: spec ").append(name);
    out.append("'s invariants, on the state the code reached.\n");
    out.append("EXTENDS ").append(name).append(", TLC\n\n");
    if (!modelValues.isEmpty()) {
      out.append("CONSTANTS ").append(String.join(", ", modelValues)).append("\n\n");
    }
    out.append("HoldsInit ==\n");
    state.forEach(
        (variable, value) -> out.append(Plain.format("  /\\ %s = %s\n", variable, text.of(value))));
    names.forEach(
        invariant -> out.append(Plain.format("  /\\ PrintT(<<\"%1$s\", %1$s>>)\n", invariant)));
    out.append("\nHoldsNext == UNCHANGED <<").append(String.join(", ", state.keySet()));
    return out.append(">>\n====\n").toString();
  }

  /** The config: the spec's constants as written, each model value, and the module's init. */
  private String config() {
    var out = new StringBuilder();
    if (!constants.isBlank()) {
      out.append("CONSTANTS").append(constants).append('\n');
    }
    if (!modelValues.isEmpty()) {
      out.append("CONSTANTS\n");
      modelValues.forEach(
          value -> out.append("    ").append(value).append(" = ").append(value).append('\n'));
    }
    return out.append("INIT HoldsInit\nNEXT HoldsNext\n").toString();
  }

  /** What TLC printed, run on {@code module} in {@code work}. */
  private String run(String tlc, Path work, String module)
      throws IOException, InterruptedException {
    var printed = work.resolve("tlc.out");
    var process =
        new ProcessBuilder(command(tlc, work, module))
            .directory(work.toFile())
            .redirectErrorStream(true)
            .redirectOutput(printed.toFile())
            .start();
    if (!process.waitFor(SECONDS, TimeUnit.SECONDS)) {
      process.destroyForcibly();
      throw new IllegalStateException("nothing in " + SECONDS + "s");
    }
    return Files.readString(printed, StandardCharsets.UTF_8);
  }

  /** TLC on {@code module}, with this build's Java, finding the spec in its own directory. */
  private List<String> command(String tlc, Path work, String module) {
    var java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    var states = work.resolve("states").toString();
    var library = "-DTLA-Library=" + directory;
    return List.of(
        java,
        "-XX:+UseParallelGC",
        library,
        "-cp",
        tlc,
        "tlc2.TLC",
        "-workers",
        "1",
        "-metadir",
        states,
        "-config",
        module + ".cfg",
        module);
  }

  /** Each invariant's value, as TLC printed it; throws with TLC's error if one is missing. */
  private Map<String, Boolean> printed(String output) {
    var out = new LinkedHashMap<String, Boolean>();
    var found = PRINTED.matcher(output);
    while (found.find()) {
      out.put(found.group("name"), found.group("value").equals("TRUE"));
    }
    if (!out.keySet().containsAll(names)) {
      throw new IllegalStateException(error(output));
    }
    return out;
  }

  /** TLC's first word on what went wrong. */
  private static String error(String output) {
    return output
        .lines()
        .map(String::strip)
        .filter(line -> !line.isEmpty())
        .filter(Invariants::wrong)
        .findFirst()
        .orElse("nothing of them");
  }

  private static boolean wrong(String line) {
    return line.startsWith("Error") || line.startsWith("Unknown") || line.startsWith("Attempted");
  }

  private static void deleted(Path work) throws IOException {
    try (var paths = Files.walk(work)) {
      for (var path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
        Files.deleteIfExists(path);
      }
    }
  }

  /** The config's sections, each keyword's text after it; plurals under their singular. */
  private static Map<String, String> sections(String config) {
    var out = new LinkedHashMap<String, String>();
    var found = SECTION.matcher(config);
    if (!found.find()) {
      return out;
    }
    while (true) {
      var keyword = singular(found.group("keyword"));
      int from = found.end();
      boolean more = found.find();
      var text = config.substring(from, more ? found.start() : config.length());
      out.merge(keyword, text, String::concat);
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

  private static Map<String, String> assigned(String constants) {
    var out = new LinkedHashMap<String, String>();
    var found = ASSIGNED.matcher(constants);
    while (found.find()) {
      out.put(found.group("name"), found.group("value").replaceAll("\\s+", " "));
    }
    return out;
  }

  /** The model values the constants declare: names in their values that aren't constants. */
  private static Set<String> modelValues(String constants, Set<String> declared) {
    var out = new LinkedHashSet<String>();
    var found = ASSIGNED.matcher(constants);
    while (found.find()) {
      for (var word : words(found.group("value"))) {
        if (!declared.contains(word) && !word.equals("TRUE") && !word.equals("FALSE")) {
          out.add(word);
        }
      }
    }
    return out;
  }

  private static List<String> words(String text) {
    var out = new ArrayList<String>();
    var found = WORD.matcher(text);
    while (found.find()) {
      out.add(found.group("word"));
    }
    return out;
  }

  private static String uncommented(String source) {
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
