package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.Choices;
import io.proptastic.core.Settings;
import io.proptastic.core.Shrinker;
import io.proptastic.core.Spans;
import io.proptastic.core.TypedChoices;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

/**
 * How far an instant shrinks across midnight (decision 227): the contract's own shrinks, which
 * every edition's test holds to.
 */
class InstantsShrinkTest {
  /** The first second past what a signed 32-bit number of them since 1970 holds. */
  private static final Instant PAST = Instant.parse("2038-01-19T03:14:08Z");

  private static final Instant FIRST = Instant.parse("1901-12-13T20:45:52Z");

  private static final InstantDomain ON_SECONDS = instants().every(Duration.ofSeconds(1));

  private record Scenario<T>(Domain<T> domain, Predicate<T> fails) {
    Shrinker.Result shrink(TypedChoices start) {
      var first = ran(Choices.spanned(start));
      assertThat(first.failed()).isTrue();
      return Shrinker.shrinkRelated(
          Objects.requireNonNull(first.drawn()),
          Shrinker.Test.replaying(this::ran),
          Settings.SHRINK_BUDGET);
    }

    private Shrinker.Ran ran(Choices choices) {
      var value = new Source(choices).draw(Spans.Label.DRAW, domain);
      return new Shrinker.Ran(choices.drawn(), fails.test(value));
    }
  }

  private static boolean late(Instant at) {
    return !at.isBefore(PAST);
  }

  private static Scenario<Instant> late(InstantDomain instants) {
    return new Scenario<>(instants, InstantsShrinkTest::late);
  }

  private static final Map<String, Scenario<?>> SCENARIOS =
      Map.of(
          "the anchor's own day",
          new Scenario<>(ON_SECONDS, at -> !at.isBefore(Instant.parse("2001-01-01T23:59:59Z"))),
          "one side",
          late(ON_SECONDS),
          "either side",
          new Scenario<>(ON_SECONDS, at -> late(at) || at.isBefore(FIRST)),
          "past the shorter side",
          late(ON_SECONDS.atLeast(Instant.parse("2030-01-01T00:00:00Z"))),
          "any time",
          late(instants()),
          "a bound's own day",
          late(ON_SECONDS.atMost(Instant.parse("2038-01-20T00:00:00Z"))),
          "two instants",
          new Scenario<>(
              domain(ON_SECONDS, ON_SECONDS, List::of),
              both -> both.stream().allMatch(InstantsShrinkTest::late)),
          "before 2001",
          new Scenario<>(ON_SECONDS, at -> at.isBefore(FIRST)));

  @Test
  void aShrinkIsEveryEditionsShrink() throws IOException {
    var shrinks =
        JsonMapper.shared().readTree(Path.of("contract/v1.json")).at("/shrinks/instants/shrinks");
    var names = new HashSet<String>();
    for (var each : shrinks) {
      var name = each.get("name").asString();
      names.add(name);
      var scenario = Objects.requireNonNull(SCENARIOS.get(name), name);

      assertThat(scenario.shrink(TypedChoices.parse(each.get("from").asString())))
          .as(name)
          .isEqualTo(
              new Shrinker.Result(
                  TypedChoices.parse(each.get("found").asString()),
                  each.get("steps").asInt(),
                  each.get("runs").asInt()));
    }
    assertThat(names).isEqualTo(SCENARIOS.keySet());
  }

  /** An edge's member says nothing of the day before, and a random try keeps no days. */
  @Test
  void onlyADayDrawnFromItsPlaceIsSaid() {
    var plain = TypedChoices.parse("0/0 5/73413 7/86399 0/1");
    var edge = TypedChoices.parse("1/1 0/6 0/1 7/86399 0/1");

    assertThat(days(Choices.spanned(plain))).containsExactly(1);
    assertThat(days(Choices.spanned(edge))).isEmpty();
    assertThat(days(Choices.replay(plain))).isEmpty();
  }

  private static int[] days(Choices choices) {
    new Source(choices).draw(dateTimes());
    return choices.drawn().days();
  }

  /** From any seed, a date-time crosses midnight as an instant does, and in a zone too. */
  @ParameterizedTest
  @ValueSource(longs = {1, 2, 3, 0x5eed})
  void aDateTimeShrinksToTheEarliestThatFails(long seed) {
    var past = LocalDateTime.parse("2038-01-19T03:14:08");

    assertThat(failure(seed, dateTimes(), past::isAfter)).contains("= 2038-01-19T03:14:08\n");
    assertThat(
            failure(seed, dateTimes().inZones(offsets()), at -> past.isAfter(at.toLocalDateTime())))
        .contains("= 2038-01-19T03:14:08Z\n");
  }

  private static <T> String failure(long seed, Domain<T> domain, Predicate<T> holds) {
    var property = forAll(domain).seed(seed);
    return assertThrows(
            AssertionError.class, () -> property.check(value -> assertTrue(holds.test(value))))
        .getMessage();
  }
}
