package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.core.Choices;
import io.proptastic.core.Settings;
import io.proptastic.core.Shrinker;
import io.proptastic.core.Spans;
import io.proptastic.core.TypedChoices;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * Which two numbers trade an amount, though they start at different minimums (decision 216): the
 * contract's own shrinks, which every edition's test holds to.
 */
class AmountsShrinkTest {
  private record Pair(long left, long right) {
    boolean sumsTo1000() {
      return left + right == 1_000;
    }

    boolean overflows() {
      return left + right < 0;
    }
  }

  private record Scenario(Domain<Pair> domain, Predicate<Pair> fails) {}

  private static Scenario to1000(LongDomain left, LongDomain right) {
    return new Scenario(domain(left, right, Pair::new), Pair::sumsTo1000);
  }

  private static LongDomain from(long min, long max) {
    return longs().atLeast(min).atMost(max);
  }

  private static final Map<String, Scenario> SCENARIOS =
      Map.of(
          "a pair that overflows",
          new Scenario(domain(longs().atLeast(1), longs().atLeast(0), Pair::new), Pair::overflows),
          "from 1 and from 0",
          to1000(from(1, 1_000), from(0, 1_000)),
          "one below 0",
          to1000(from(-1_000, 1_000), from(0, 1_000)),
          "unlike mosts",
          to1000(from(1, 999), from(1, 1_000)),
          "unlike types",
          new Scenario(
              domain(
                  from(1, 1_000),
                  integers().atLeast(0).atMost(1_000),
                  (left, right) -> new Pair(left, right)),
              Pair::sumsTo1000));

  @Test
  void aShrinkIsEveryEditionsShrink() throws IOException {
    var shrinks =
        JsonMapper.shared().readTree(Path.of("contract/v1.json")).at("/shrinks/amounts/shrinks");
    var names = new HashSet<String>();
    for (var each : shrinks) {
      var name = each.get("name").asString();
      names.add(name);
      var scenario = Objects.requireNonNull(SCENARIOS.get(name), name);
      var start = TypedChoices.parse(each.get("from").asString());

      assertThat(shrink(scenario, start))
          .as(name)
          .isEqualTo(
              new Shrinker.Result(
                  TypedChoices.parse(each.get("found").asString()),
                  each.get("steps").asInt(),
                  each.get("runs").asInt()));
    }
    assertThat(names).isEqualTo(SCENARIOS.keySet());
  }

  private static Shrinker.Result shrink(Scenario scenario, TypedChoices start) {
    var first = ran(scenario, Choices.spanned(start));
    assertThat(first.failed()).isTrue();
    return Shrinker.shrinkRelated(
        Objects.requireNonNull(first.drawn()),
        Shrinker.Test.replaying(replay -> ran(scenario, replay)),
        Settings.SHRINK_BUDGET);
  }

  private static Shrinker.Ran ran(Scenario scenario, Choices choices) {
    var pair = new Source(choices).draw(Spans.Label.DRAW, scenario.domain());
    return new Shrinker.Ran(choices.drawn(), scenario.fails().test(pair));
  }
}
