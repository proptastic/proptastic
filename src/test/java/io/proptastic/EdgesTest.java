package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.core.Choices;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import io.proptastic.core.Shrinker;
import io.proptastic.core.TypedChoices;
import io.proptastic.serials.Serial;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A counterexample found at an edge shrinks among the edges, then out of them to the smallest value
 * that fails, edge or not: one rule for every domain with edges (decision 80). Each test runs many
 * seeds, as an edge is found on some and not others.
 */
class EdgesTest {
  private static final int SEEDS = 100;

  @BeforeEach
  void freshly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.CORPUS, "off");
  }

  @AfterEach
  void asBefore() {
    System.clearProperty(Settings.REPLAY);
    System.clearProperty(Settings.CORPUS);
  }

  /** The counterexample a property that fails on {@code fails} shrinks to; empty if it passed. */
  private static <T> Optional<String> shrunk(Domain<T> domain, long seed, Predicate<T> fails) {
    try {
      forAll(domain)
          .seed(seed)
          .check(value -> {
            if (fails.test(value)) {
              throw new AssertionError("fails on " + value);
            }
          });
      return Optional.empty();
    } catch (PropertyFailure failure) {
      return failure
          .getMessage()
          .lines()
          .filter(line -> line.contains("value = "))
          .map(line -> line.substring(line.indexOf("value = ") + "value = ".length()))
          .findFirst();
    }
  }

  /** Whether every seed that fails shrinks to {@code smallest}, and nearly all fail. */
  private static <T> void everySeedShrinksTo(
      Domain<T> domain, Predicate<T> fails, String smallest) {
    assertThat(failingSeeds(domain, fails, smallest)).isGreaterThan(SEEDS * 9 / 10);
  }

  /** How many seeds fail, each shrinking to {@code smallest}. */
  private static <T> int failingSeeds(Domain<T> domain, Predicate<T> fails, String smallest) {
    int failed = 0;
    for (long seed = 1; seed <= SEEDS; seed++) {
      var line = shrunk(domain, seed, fails);
      if (line.isPresent()) {
        failed++;
        assertThat(line.get()).as("seed %d", seed).isEqualTo(smallest);
      }
    }
    return failed;
  }

  /** Once, 16 seeds in 100 stopped at the edge PT23H. */
  @Test
  void aDurationLeavesItsEdgesForASmallerLength() {
    everySeedShrinksTo(durations(), length -> length.compareTo(Duration.ofHours(2)) > 0, "PT2H1S");
  }

  /** Once, a seed stopped at a month end, 31 May 2000, the nearest the anchor of its class. */
  @Test
  void aDateLeavesItsCalendarEdgesForTheNearestDayThatFails() {
    var cutoff = LocalDate.of(2000, 6, 15);
    everySeedShrinksTo(dates(), day -> day.isBefore(cutoff), "2000-06-14");
  }

  /** A leap year the rule forgets is found at an edge, 1600, and shrinks past the edges to 400. */
  @Test
  void anEdgeOfYourOwnShrinksToTheSmallestValueThatFails() {
    var years = integers().atLeast(1).atMost(3000).edges(1600, 1700, 1800, 1900, 2000, 2100);
    everySeedShrinksTo(years, year -> year % 400 == 0, "400");
  }

  /** An offset found at an edge, +05:45, shrinks past the edges to the least minutes that fail. */
  @Test
  void anOffsetLeavesItsEdgesForFewerMinutes() {
    everySeedShrinksTo(offsets(), offset -> offset.getTotalSeconds() > 3_600, "+01:01");
  }

  /** A failure only edges give still shrinks among them: to the leap day nearest the anchor. */
  @Test
  void aFailureOnlyAnEdgeGivesStillShrinksAmongTheEdges() {
    Predicate<LocalDate> leapDay = day -> day.getMonthValue() == 2 && day.getDayOfMonth() == 29;
    assertThat(failingSeeds(dates(), leapDay, "2000-02-29")).isGreaterThan(SEEDS / 2);
  }

  /** A byte string found at all 0xFF shrinks past the edges to the one byte that fails. */
  @Test
  void bytesLeaveTheirEdgesForTheLeastByteThatFails() {
    everySeedShrinksTo(
        bytes(), drawn -> anyAtLeast(drawn, 0x80), "HexFormat.of().parseHex(\"80\")");
  }

  private static boolean anyAtLeast(byte[] drawn, int least) {
    for (byte each : drawn) {
      if ((each & 0xff) >= least) {
        return true;
      }
    }
    return false;
  }

  /** Each edge a domain draws is one its plain path draws too, from the plain choices said. */
  @Test
  void anEdgeSaysTheChoicesItsDomainDrawsItFromPlainly() {
    var domains =
        List.<Domain<?>>of(
            durations(),
            dates(),
            dates()
                .excluding(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
                .atLeast(LocalDate.of(2026, 1, 1)),
            dateTimes(),
            instants(),
            offsets(),
            decimals().places(2),
            bytes(),
            integers().edges(7, 1_000),
            integers().named("count").edges(7, 1_000),
            dateTimes().inZones(zones()),
            dates().inSerials(Serial.EXCEL_1900),
            dateTimes().inSerials(Serial.OLE_AUTOMATION));
    for (var domain : domains) {
      assertThat(plainlyDrawn(domain)).as(domain.shape()).isGreaterThan(20);
    }
  }

  /** How many of 1,000 draws were edges said plainly, each checked by drawing it so. */
  private static <T> int plainlyDrawn(Domain<T> domain) {
    var random = new SplittableRandom(0x5eedL);
    int edges = 0;
    for (int each = 0; each < 1_000; each++) {
      var choices = Choices.random(random.split());
      T value = domain.drawFrom(new Source(choices));
      var drawn = choices.drawn();
      if (drawn.edged()) {
        edges++;
        var plainly = Choices.replay(drawn.plain());
        assertThat(domain.drawFrom(new Source(plainly))).isEqualTo(value);
        assertThat(plainly.drawn()).isEqualTo(drawn.plain());
        assertThat(plainly.drawn().edged()).isFalse();
      }
    }
    return edges;
  }

  /** A leap day drawn plainly, not as an edge, shrinks among the leap days too. */
  @Test
  void aLeapDayDrawnPlainlyShrinksAmongTheEdges() {
    Predicate<LocalDate> leapDay = day -> day.getMonthValue() == 2 && day.getDayOfMonth() == 29;
    assertThat(shrunkFrom(dates(), LocalDate.of(2088, 2, 29), leapDay))
        .isEqualTo(LocalDate.of(2000, 2, 29));
  }

  /** What a failure on {@code fails} shrinks to from {@code found}, drawn by the plain path. */
  private static <T> T shrunkFrom(Domain<T> domain, T found, Predicate<T> fails) {
    var start = Choices.replay(TypedChoices.untyped(domain.plainChoices(found)));
    assertThat(domain.drawFrom(new Source(start))).isEqualTo(found);
    Shrinker.Test failing =
        candidate -> {
          var choices = Choices.replay(candidate);
          return fails.test(domain.drawFrom(new Source(choices)))
              ? Optional.of(choices.drawn())
              : Optional.empty();
        };
    var shrunk = Shrinker.shrink(start.drawn(), failing, 10_000).choices();
    return domain.drawFrom(new Source(Choices.replay(shrunk)));
  }
}
