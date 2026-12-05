package io.proptastic;

import io.proptastic.core.Plain;
import io.proptastic.core.Setting;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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
  private static final Pattern WORD = Pattern.compile("(?<word>[A-Za-z_]\\w*)");
  private static final Pattern STRING = Pattern.compile("\"(?:[^\"\\\\]|\\\\.)*\"");

  /** {@code <<"Within", TRUE>>}: what the module TLC checks prints of each invariant. */
  private static final Pattern PRINTED =
      Pattern.compile("^<<\"(?<name>\\w+)\", (?<value>TRUE|FALSE)>>$", Pattern.MULTILINE);

  /** The most a shown definition takes; a longer one shows only the values it names. */
  private static final int SHOWN = 60;

  private static final long SECONDS = 60;

  private final SpecConfig spec;
  private final List<String> names;
  private final Map<String, String> values;

  Invariants(SpecConfig spec) {
    this.spec = spec;
    this.names = spec.invariants();
    this.values = spec.values();
  }

  /**
   * What spec {@code name}'s config and modules beside {@code graph} declare; no invariants when
   * either isn't there.
   */
  static Invariants beside(String name, Path graph) {
    return new Invariants(SpecConfig.beside(name, graph));
  }

  /** The invariants the config names. */
  List<String> names() {
    return names;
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

  List<String> unchecked(String why) {
    return List.of(Plain.format("  invariants %s not checked: %s", String.join(", ", names), why));
  }

  /** {@code breaks invariant Within: …} for each broken, then {@code keeps invariants …}. */
  List<String> said(Map<String, Boolean> holds, Map<String, ?> state) {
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
    var lines = spec.sources().split("\n", -1);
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
    return spec.variables().contains("last");
  }

  /** What TLC printed of each invariant, run with {@code state} as the only initial state. */
  private Map<String, Boolean> checked(String tlc, Map<String, Object> state)
      throws IOException, InterruptedException {
    var module = spec.name() + "Holds";
    var config = spec.constantsConfig() + "INIT HoldsInit\nNEXT HoldsNext\n";
    var job = new TlcProcess.Job(module, Map.of(module, module(module, state)), config);
    return printed(TlcProcess.run(tlc, spec.directory(), job, SECONDS));
  }

  /** The module: the spec extended, its initial state the code's, printing each invariant. */
  private String module(String module, Map<String, Object> state) {
    var models = spec.modelValues();
    var text = new TlaText(models);
    var out = new StringBuilder();
    out.append("---- MODULE ").append(module).append(" ----\n");
    out.append("\\* Written by proptastic: spec ").append(spec.name());
    out.append("'s invariants, on the state the code reached.\n");
    out.append("EXTENDS ").append(spec.name()).append(", TLC\n\n");
    if (!models.isEmpty()) {
      out.append("CONSTANTS ").append(String.join(", ", models)).append("\n\n");
    }
    out.append("HoldsInit ==\n");
    state.forEach(
        (variable, value) -> out.append(Plain.format("  /\\ %s = %s\n", variable, text.of(value))));
    out.append(printing());
    out.append("\nHoldsNext == UNCHANGED <<").append(String.join(", ", state.keySet()));
    return out.append(">>\n====\n").toString();
  }

  /** {@code /\ PrintT(<<"Within", Within>>)}, a line for each invariant, for an initial state. */
  String printing() {
    return names.stream()
        .map(invariant -> Plain.format("  /\\ PrintT(<<\"%1$s\", %1$s>>)\n", invariant))
        .collect(Collectors.joining());
  }

  /** Each invariant's value, as TLC printed it; throws with TLC's error if one is missing. */
  Map<String, Boolean> printed(String output) {
    var out = new LinkedHashMap<String, Boolean>();
    var found = PRINTED.matcher(output);
    while (found.find()) {
      out.put(found.group("name"), found.group("value").equals("TRUE"));
    }
    if (!out.keySet().containsAll(names)) {
      throw new IllegalStateException(TlcProcess.error(output, "nothing of them"));
    }
    return out;
  }
}
