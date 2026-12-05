package io.proptastic;

import io.proptastic.core.Plain;
import io.proptastic.core.Setting;
import io.proptastic.core.TlaValue;
import io.proptastic.tla.Followed;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * What a failure that TLC traces found says of the step the spec doesn't allow, from one more TLC
 * run, made only for the failure that's shown: the states the spec allows from the state before the
 * step, by the step's action, and which of the config's invariants the code's state keeps. It's the
 * same message the graph gives.
 */
final class TracedStep {
  /** {@code <<"proptastic allowed", [x |-> 4]>>}: a state the spec allows. */
  private static final Pattern ALLOWED =
      Pattern.compile("^<<\"proptastic allowed\", (?<state>.*)>>$", Pattern.MULTILINE);

  private static final long SECONDS = 60;

  /** What TLC said: the states allowed, or none, and the invariants' lines. */
  record Said(@Nullable List<Map<String, @Nullable Object>> allowed, List<String> invariants) {}

  private final SpecConfig spec;
  private final Followed.Written followed;
  private final List<String> variables;
  private final Invariants invariants;

  TracedStep(SpecConfig spec, Followed.Written followed, List<String> variables) {
    this.spec = spec;
    this.followed = followed;
    this.variables = variables;
    this.invariants = new Invariants(spec);
  }

  /**
   * What TLC says of the step {@code last} from {@code before} to {@code did}; with TLC failing,
   * nothing allowed is known, and the invariants say why.
   */
  Said of(
      Map<String, @Nullable Object> before,
      List<@Nullable Object> last,
      Map<String, @Nullable Object> did) {
    var tlc = Setting.TLC.value();
    if (tlc == null) {
      return new Said(
          null, invariants.unchecked("set " + Setting.TLC.env() + " to TLC's tla2tools.jar"));
    }
    try {
      var printed = run(tlc, before, last, did);
      var allowed = allowed(printed);
      var kept = names() ? invariants.said(invariants.printed(printed), did) : List.<String>of();
      return new Said(allowed, kept);
    } catch (IllegalArgumentException | IllegalStateException | IOException e) {
      return new Said(null, List.of("  TLC said " + e.getMessage()));
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return new Said(null, List.of());
    }
  }

  /** Whether the invariants are said: the config names some, and it isn't a mutant's run. */
  private boolean names() {
    return !invariants.names().isEmpty() && Setting.MUTANT.value() == null;
  }

  private String run(
      String tlc,
      Map<String, @Nullable Object> before,
      List<@Nullable Object> last,
      Map<String, @Nullable Object> did)
      throws IOException, InterruptedException {
    var name = spec.name() + "Step";
    var module = module(name, before, last, did);
    var config = spec.constantsConfig() + "INIT TracedInit\nNEXT TracedNext\n";
    var modules = Map.of(followed.name(), followed.module(), name, module);
    var printed =
        TlcProcess.run(tlc, spec.directory(), new TlcProcess.Job(name, modules, config), SECONDS);
    if (!printed.contains("Model checking completed. No error has been found.")) {
      throw new IllegalStateException(TlcProcess.error(printed, "nothing of the step"));
    }
    return printed;
  }

  private static List<Map<String, @Nullable Object>> allowed(String printed) {
    var out = new ArrayList<Map<String, @Nullable Object>>();
    var found = ALLOWED.matcher(printed);
    while (found.find()) {
      if (Spec.plain(TlaValue.read(found.group("state"))) instanceof Map<?, ?> state) {
        var shown = new java.util.TreeMap<String, @Nullable Object>();
        state.forEach((key, value) -> shown.put(String.valueOf(key), value));
        if (!out.contains(shown)) {
          out.add(shown);
        }
      }
    }
    return out;
  }

  /**
   * The module: two initial states, the one before the step, whose only step out is the step's
   * action, printing each state it reaches, and the code's, printing each invariant.
   */
  private String module(
      String name,
      Map<String, @Nullable Object> before,
      List<@Nullable Object> last,
      Map<String, @Nullable Object> did) {
    var text = new TlaText(spec.modelValues());
    return header(name)
        + "TracedInit ==\n  \\/ /\\ traced = \"before\" /\\ last = <<\"Init\">>\n"
        + assigned(before, text)
        + "  \\/ /\\ traced = \"did\" /\\ last = "
        + text.of(last)
        + "\n"
        + assigned(did, text)
        + (names() ? invariants.printing().replace("  /\\", "     /\\") : "")
        + next(text.of(last));
  }

  /** The module's name, what it extends, and its model values and variable. */
  private String header(String name) {
    var models = spec.modelValues();
    var out = new StringBuilder();
    out.append("---- MODULE ").append(name).append(" ----\n");
    out.append("\\* Written by proptastic: what spec ").append(spec.name());
    out.append(" allows of a step it doesn't, and the invariants of the code's state.\n");
    out.append("EXTENDS ").append(followed.name()).append(", TLC\n\n");
    if (!models.isEmpty()) {
      out.append("CONSTANTS ").append(String.join(", ", models)).append("\n\n");
    }
    return out.append("VARIABLE traced\n\n").toString();
  }

  /** The step out of the state before: the step's action, printing each state it reaches. */
  private String next(String last) {
    var reached =
        variables.stream()
            .map(variable -> variable + " |-> " + variable + "'")
            .collect(Collectors.joining(", ", "[", "]"));
    return Plain.format(
        """

        TracedNext ==
          \\/ /\\ traced = "before" /\\ traced' = "allowed" /\\ last' = %s /\\ %s
             /\\ PrintT(<<"proptastic allowed", %s>>)
          \\/ /\\ traced # "before" /\\ UNCHANGED <<traced, last, %s>>
        ====
        """,
        last, TlcTraces.configured(followed, "NEXT"), reached, String.join(", ", variables));
  }

  private String assigned(Map<String, @Nullable Object> state, TlaText text) {
    return variables.stream()
        .map(variable -> Plain.format("     /\\ %s = %s\n", variable, text.of(state.get(variable))))
        .collect(Collectors.joining());
  }
}
