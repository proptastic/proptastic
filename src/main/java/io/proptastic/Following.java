package io.proptastic;

import io.proptastic.core.HowSure;
import io.proptastic.core.Json;
import io.proptastic.core.Plain;
import io.proptastic.core.Show;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * What following a model checks on each try, and after them: the code's answer is the one the model
 * allows, every outcome the model names came up, and the line a pass prints.
 */
final class Following {
  private Following() {}

  /** What the tries reached: each outcome's count, and the smallest input that reached it. */
  record Reached(Map<String, Integer> counts, Map<String, String> smallest) {
    Reached() {
      this(new LinkedHashMap<>(), new java.util.HashMap<>());
    }
  }

  /**
   * One try: the model's answer, then the code's, which must be it. Each outcome's count goes up,
   * and its smallest input is kept, as {@link #smaller} picks it, unless the try is one {@code
   * nondeterministic} runs again.
   */
  static void oneTry(
      Model.Running model, PropertyChain.Answering answer, Object[] values, Reached reached)
      throws Throwable {
    var input = input(values);
    var said = model.ask(values);
    var did = Json.plain(answer.answer(values));
    if (!Determinism.runningAgain()) {
      reached.counts().merge(said.outcome(), 1, Integer::sum);
      reached.smallest().merge(said.outcome(), input, Following::smaller);
    }
    if (!Json.same(said.value(), did)) {
      throw new AssertionError(
          Plain.format(
              "does not follow %s (%s)\nmodel %s said %s, code said %s (outcome %s)",
              named(model),
              model.kind,
              model.name,
              shown(said.value()),
              shown(did),
              said.outcome()));
    }
  }

  /** What a model's outcome that never came up in {@code tries} fails with. */
  private static String neverCameUp(
      Model.Running model, Model.Outcome outcome, int tries, Runner.Again again) {
    return Plain.format(
        ("model %s's outcome %s (%s) never came up in %,d tries%s, so following it said"
            + " nothing of that case: widen the domains, or say why it can't with"
            + " .unreachable(\"%s\", \"…\")%s"),
        model.name,
        outcome.name(),
        outcome.about(),
        tries,
        again.seed(),
        outcome.name(),
        again.rerun());
  }

  /**
   * Fails when an outcome the model names never came up and isn't said to be unreachable, or one
   * said to be unreachable came up: either way the tries said less than a pass would claim.
   */
  static void floor(
      Model.Running model,
      Map<String, Integer> counts,
      Map<String, String> unreachable,
      Runner.Again again) {
    int tries = counts.values().stream().mapToInt(Integer::intValue).sum();
    for (var outcome : model.outcomes) {
      var name = outcome.name();
      boolean came = counts.containsKey(name);
      if (unreachable.containsKey(name) && came) {
        var what = Plain.format("model %s's outcome %s", model.name, name);
        throw new AssertionError(
            cameUpAnyway(
                what, counts.getOrDefault(name, 0), unreachable.getOrDefault(name, ""), again));
      }
      if (!came && !unreachable.containsKey(name)) {
        throw new AssertionError(neverCameUp(model, outcome, tries, again));
      }
    }
  }

  /**
   * {@code model Calendar.isLeap's outcome century came up 3 times (seed 0x5eed), but .unreachable
   * said: …}: {@code what}, which {@code .unreachable} said can't come up, came up, with how to see
   * it again.
   */
  static String cameUpAnyway(String what, int count, String said, Runner.Again again) {
    return Plain.format(
        "%s came up %,d times%s, but .unreachable said: %s%s",
        what, count, again.seed(), said, again.rerun());
  }

  /**
   * {@code followed model Trading.reserve 0.1.0 on 1,000 tries (Lean; proved reserve_keeps_within)
   * · outcomes approved 640 · rejected 360}: what a pass checked, and which version of the model.
   * Then how sure it is of inputs drawn as these were, from the random tries it passed.
   */
  static String claim(
      Model.Running model,
      Map<String, Integer> counts,
      Map<String, String> unreachable,
      int passed) {
    int tries = counts.values().stream().mapToInt(Integer::intValue).sum();
    var proved = model.proved.isEmpty() ? "" : "; proved " + String.join(", ", model.proved);
    var outcomes =
        model.outcomes.stream()
            .map(
                outcome ->
                    unreachable.containsKey(outcome.name())
                        ? outcome.name() + " unreachable (" + unreachable.get(outcome.name()) + ")"
                        : outcome.name()
                            + " "
                            + Plain.format("%,d", counts.getOrDefault(outcome.name(), 0)))
            .collect(Collectors.joining(" · "));
    var claim =
        Plain.format(
            "followed %s on %,d tries (%s%s) · outcomes %s",
            named(model), tries, model.kind, proved, outcomes);
    return claim + HowSure.told(passed, HowSure.Unit.TRIES);
  }

  /** The model as a pass's event names it: its name, version, kind and what it proved. */
  static Map<String, Object> model(Model.Running model) {
    return model(model.name, model.version.orElse(null), model.kind, model.proved);
  }

  /** A model as an event names it, {@code version} null when it has none. */
  static Map<String, Object> model(
      String name, @Nullable String version, String kind, List<String> proved) {
    var out = new LinkedHashMap<String, Object>();
    out.put("name", name);
    out.put("version", version);
    out.put("kind", kind);
    out.put("proved", List.copyOf(proved));
    return out;
  }

  /**
   * Each of the model's outcomes as a pass's event lists them, with how often it came up and the
   * smallest input that reached it.
   */
  static List<Map<String, Object>> outcomes(
      Model.Running model, Reached reached, Map<String, String> unreachable) {
    var counts = reached.counts();
    var smallest = reached.smallest();
    var out = new ArrayList<Map<String, Object>>();
    for (var outcome : model.outcomes) {
      var name = outcome.name();
      var listed =
          outcome(name, outcome.about(), counts.getOrDefault(name, 0), unreachable.get(name));
      var input = smallest.get(name);
      if (input != null) {
        listed.put("smallest", input);
      }
      out.add(listed);
    }
    return out;
  }

  /** A try's values as {@code explain} shows the smallest input: each shown, a comma apart. */
  static String input(Object[] values) {
    var shown = new ArrayList<String>();
    for (var value : values) {
      shown.add(shown(value));
    }
    return String.join(", ", shown);
  }

  /**
   * The smaller of two inputs as shown: the shorter, then the first in order, so the same tries
   * keep the same one on every machine.
   */
  static String smaller(String one, String other) {
    if (one.length() != other.length()) {
      return one.length() < other.length() ? one : other;
    }
    return one.compareTo(other) <= 0 ? one : other;
  }

  /**
   * An outcome as an event lists it: its name, what it means if the model says, the tries it came
   * up on, and why it can't, when {@code .unreachable} said.
   */
  static Map<String, Object> outcome(
      String name, @Nullable String about, int count, @Nullable String unreachable) {
    var out = new LinkedHashMap<String, Object>();
    out.put("name", name);
    out.put("about", about);
    out.put("count", count);
    if (unreachable != null) {
      out.put("unreachable", unreachable);
    }
    return out;
  }

  /** {@code model Trading.reserve 0.1.0}: the model, and its version when it has one. */
  static String named(Model.Running model) {
    return "model " + model.name + model.version.map(version -> " " + version).orElse("");
  }

  private static String shown(@Nullable Object value) {
    return value == null ? "null" : Show.of(value);
  }
}
