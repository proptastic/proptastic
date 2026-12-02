package io.proptastic;

import io.proptastic.core.Json;
import io.proptastic.core.Show;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * What following a model checks on each try, and after them: the code's answer is the one the model
 * allows, every outcome the model names came up, and the line a pass prints.
 */
final class Following {
  private Following() {}

  /** One try: the model's answer, then the code's, which must be it. */
  static void oneTry(
      Model.Running model,
      PropertyChain.Answering answer,
      Object[] values,
      Map<String, Integer> counts)
      throws Throwable {
    var said = model.ask(values);
    var did = Json.plain(answer.answer(values));
    counts.merge(said.outcome(), 1, Integer::sum);
    if (!Objects.equals(said.value(), did)) {
      throw new AssertionError(
          "does not follow %s (%s)\nmodel %s said %s, code said %s (outcome %s)"
              .formatted(
                  named(model),
                  model.kind,
                  model.name,
                  shown(said.value()),
                  shown(did),
                  said.outcome()));
    }
  }

  /**
   * Fails when an outcome the model names never came up and isn't said to be unreachable, or one
   * said to be unreachable came up: either way the tries said less than a pass would claim.
   */
  static void floor(
      Model.Running model, Map<String, Integer> counts, Map<String, String> unreachable) {
    int tries = counts.values().stream().mapToInt(Integer::intValue).sum();
    for (var outcome : model.outcomes) {
      var name = outcome.name();
      boolean came = counts.containsKey(name);
      if (unreachable.containsKey(name) && came) {
        throw new AssertionError(
            "model %s's outcome %s came up %d times, but .unreachable said: %s"
                .formatted(model.name, name, counts.get(name), unreachable.get(name)));
      }
      if (!came && !unreachable.containsKey(name)) {
        throw new AssertionError(
            ("model %s's outcome %s (%s) never came up in %d tries, so following it said nothing"
                    + " of that case: widen the domains, or say why it can't with"
                    + " .unreachable(\"%s\", \"…\")")
                .formatted(model.name, name, outcome.about(), tries, name));
      }
    }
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
                        : outcome.name() + " " + counts.getOrDefault(outcome.name(), 0))
            .collect(Collectors.joining(" · "));
    var claim =
        "followed %s on %,d tries (%s%s) · outcomes %s"
            .formatted(named(model), tries, model.kind, proved, outcomes);
    return claim
        + HowSure.line(passed, "try", "tries", "inputs").map(line -> "\n" + line).orElse("");
  }

  /** {@code model Trading.reserve 0.1.0}: the model, and its version when it has one. */
  static String named(Model.Running model) {
    return "model " + model.name + model.version.map(version -> " " + version).orElse("");
  }

  private static String shown(@Nullable Object value) {
    return value == null ? "null" : Show.of(value);
  }
}
