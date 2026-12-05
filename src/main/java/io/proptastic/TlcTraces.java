package io.proptastic;

import io.proptastic.core.Plain;
import io.proptastic.tla.Followed;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * One TLC job that judges some of a property's steps, each once: a module, {@code <Spec>Traced},
 * that extends the module {@link Followed} writes, holds the steps as data, and has TLC ask the
 * spec of each whether it allows it (Cirstea, Kuppe, Loillier, Merz and Rosset, "Validating Traces
 * of Distributed Programs Against TLA+ Specifications"). Every spec variable is given, so TLC
 * searches nothing: each step is an initial state, the state before it, and is judged by its one
 * step out. TLC prints only the steps it doesn't find the spec's own, so a big job prints little.
 */
final class TlcTraces {
  /** {@code <<"proptastic", 12, "not">>}: what TLC printed of step 12. */
  private static final Pattern SAID =
      Pattern.compile(
          "^<<\"proptastic\", (?<step>\\d+), \"(?<verdict>unchanged|not)\">>$", Pattern.MULTILINE);

  private static final Pattern NAMED = Pattern.compile("\\b(?<keyword>INIT|NEXT)\\s+(?<name>\\w+)");

  /** As long as TLC may take: a job of 200,000 steps took 5 s in the spike. */
  private static final long SECONDS = 600;

  private final SpecConfig spec;
  private final Followed.Written followed;
  private final List<String> variables;

  TlcTraces(SpecConfig spec, Followed.Written followed, List<String> variables) {
    this.spec = spec;
    this.followed = followed;
    this.variables = variables;
  }

  /** What TLC, the jar {@code tlc}, says of each of {@code judged}, which {@code steps} holds. */
  Map<TracedSteps.Step, TracedSteps.Verdict> judged(
      String tlc, TracedSteps steps, List<TracedSteps.Step> judged) {
    var name = spec.name() + "Traced";
    var modules = Map.of(followed.name(), followed.module(), name, module(name, steps, judged));
    var config = spec.constantsConfig() + "INIT TracedInit\nNEXT TracedNext\n";
    String printed;
    try {
      printed =
          TlcProcess.run(tlc, spec.directory(), new TlcProcess.Job(name, modules, config), SECONDS);
    } catch (IOException | IllegalStateException e) {
      throw new IllegalStateException(couldnt(String.valueOf(e.getMessage())), e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(couldnt("interrupted"), e);
    }
    return verdicts(printed, judged);
  }

  private String couldnt(String why) {
    return Plain.format("TLC couldn't judge spec %s's steps: %s", spec.name(), why);
  }

  /** Each step's verdict: the spec's own step, unless TLC printed otherwise. */
  private Map<TracedSteps.Step, TracedSteps.Verdict> verdicts(
      String printed, List<TracedSteps.Step> judged) {
    if (!printed.contains("Model checking completed. No error has been found.")) {
      throw new IllegalStateException(couldnt(TlcProcess.error(printed, "it printed no verdict")));
    }
    var out = new LinkedHashMap<TracedSteps.Step, TracedSteps.Verdict>();
    judged.forEach(step -> out.put(step, TracedSteps.Verdict.TAKEN));
    var said = SAID.matcher(printed);
    while (said.find()) {
      var step = judged.get(Integer.parseInt(said.group("step")) - 1);
      out.put(
          step,
          said.group("verdict").equals("not")
              ? TracedSteps.Verdict.NOT_ALLOWED
              : TracedSteps.Verdict.UNCHANGED);
    }
    return out;
  }

  /**
   * The module: the job's states, lasts and steps as data, renumbered to only those it uses, and
   * the init and next that judge each step.
   */
  private String module(String name, TracedSteps steps, List<TracedSteps.Step> judged) {
    var text = new TlaText(spec.modelValues());
    var states = new Numbered<Map<String, @Nullable Object>>();
    var lasts = new Numbered<List<@Nullable Object>>();
    var rows = new ArrayList<String>();
    for (var step : judged) {
      int before = states.of(steps.state(step.before()));
      int last = step.first() ? 0 : lasts.of(steps.last(step.last()));
      int after = step.first() ? 0 : states.of(steps.state(step.after()));
      rows.add(Plain.format("<<%d, %d, %d>>", before, last, after));
    }
    var out = new StringBuilder();
    out.append(header(name));
    out.append("TracedStates == <<\n  ")
        .append(
            states.items().stream()
                .map(state -> record(state, text))
                .collect(Collectors.joining(",\n  ")))
        .append("\n>>\n\n");
    out.append("TracedLasts == <<")
        .append(lasts.items().stream().map(text::of).collect(Collectors.joining(", ")))
        .append(">>\n\n");
    out.append("TracedSteps == <<").append(String.join(", ", rows)).append(">>\n\n");
    return out.append(judging()).append("====\n").toString();
  }

  /** The module's name, what it extends, and its model values and variable. */
  private String header(String name) {
    var out = new StringBuilder();
    out.append("---- MODULE ").append(name).append(" ----\n");
    out.append("\\* Written by proptastic: steps a property's runs took, each judged by spec ");
    out.append(spec.name()).append(".\n");
    out.append("EXTENDS ").append(followed.name()).append(", TLC\n\n");
    var models = spec.modelValues();
    if (!models.isEmpty()) {
      out.append("CONSTANTS ").append(String.join(", ", models)).append("\n\n");
    }
    return out.append("VARIABLE traced\n\n").toString();
  }

  /** {@code [position |-> 80, status |-> (A :> "new")]}: a state, every spec variable given. */
  private String record(Map<String, ?> state, TlaText text) {
    return variables.stream()
        .map(variable -> variable + " |-> " + text.of(state.get(variable)))
        .collect(Collectors.joining(", ", "[", "]"));
  }

  /**
   * Each step's verdict, then each step an initial state, the state before it, and the step out of
   * it that judges it: TLA+ defines an operator before it's used.
   */
  private String judging() {
    var initial =
        variables.stream()
            .map(
                variable ->
                    Plain.format("%1$s = TracedStates[TracedSteps[traced][1]].%1$s", variable))
            .collect(Collectors.joining("\n              /\\ "));
    return verdicts()
        + Plain.format(
            """
            TracedInit == /\\ traced \\in DOMAIN TracedSteps
                          /\\ last = <<"Init">>
                          /\\ %s

            TracedNext == UNCHANGED <<traced, last, %s>> /\\ TracedJudged

            """,
            initial, String.join(", ", variables));
  }

  /**
   * A step's verdict: the spec's step if the spec reaches the state after by the step's action,
   * unchanged if it changed nothing where the spec has no such step, else not allowed. A run's
   * first state is judged by the spec's init. TLC prints each verdict but the first.
   */
  private String verdicts() {
    var next = configured(followed, "NEXT");
    var primed =
        variables.stream()
            .map(variable -> Plain.format("%1$s' = after.%1$s", variable))
            .collect(Collectors.joining(" /\\ "));
    return Plain.format(
        """
        TracedVerdict(step) ==
          LET after == TracedStates[step[3]]
              done == TracedLasts[step[2]]
          IN IF ENABLED (last' = done /\\ %s /\\ %s) THEN "taken"
             ELSE IF TracedStates[step[1]] = after /\\ ~ENABLED (last' = done /\\ %s)
                  THEN "unchanged"
             ELSE "not"

        TracedJudged ==
          LET step == TracedSteps[traced]
              verdict == IF step[2] = 0 THEN IF %s THEN "taken" ELSE "not"
                         ELSE TracedVerdict(step)
          IN verdict = "taken" \\/ PrintT(<<"proptastic", traced, verdict>>)

        """,
        primed, next, next, configured(followed, "INIT"));
  }

  /** The operator {@code followed}'s config names after {@code keyword}: {@code NEXT Next}. */
  static String configured(Followed.Written followed, String keyword) {
    var found = NAMED.matcher(SpecConfig.uncommented(followed.config()));
    while (found.find()) {
      if (found.group("keyword").equals(keyword)) {
        return found.group("name");
      }
    }
    throw new IllegalStateException("the followed config names no " + keyword);
  }

  /** Items numbered from 1 in the order first asked for. */
  private static final class Numbered<T> {
    private final Map<T, Integer> ids = new LinkedHashMap<>();

    int of(T item) {
      return ids.computeIfAbsent(item, any -> ids.size() + 1);
    }

    List<T> items() {
      return List.copyOf(ids.keySet());
    }
  }
}
