package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** proptastic-rs's second line of a search: how many properties, and what ends each search. */
class SearchingTest {
  private static final Optional<Duration> HALF_AN_HOUR = Optional.of(Duration.ofMinutes(30));

  private static final String UNTIL = "until the first counterexample or Ctrl-C";

  /** What's said after how many of the 214 properties are searched. */
  private static String ends(int count, Optional<Duration> time, Optional<Long> tries, int by) {
    var line = new Searching(count, 214, time, tries, by).line();
    return line.substring(line.indexOf(", ") + 2);
  }

  @Test
  void itSaysHowManyOfThePropertiesItSearches() {
    var tries = Optional.of(5L);
    assertThat(new Searching(6, 214, Optional.empty(), tries, 1).line())
        .isEqualTo("fuzz: searching 6 of 214 properties, 5 tries each");
    assertThat(new Searching(1, 214, Optional.empty(), tries, 1).line())
        .isEqualTo("fuzz: searching 1 of 214 properties, 5 tries");
    assertThat(new Searching(214, 214, Optional.empty(), tries, 1).line())
        .isEqualTo("fuzz: searching all 214 properties, 5 tries each");
    assertThat(new Searching(1, 1, Optional.empty(), tries, 1).line())
        .isEqualTo("fuzz: searching 1 property, 5 tries");
  }

  @Test
  void theTimeEachHasIsItsShareOfItsWorkers() {
    var none = Optional.<Long>empty();
    assertThat(ends(6, HALF_AN_HOUR, none, 1)).isEqualTo("5m each");
    assertThat(ends(1, HALF_AN_HOUR, none, 1)).isEqualTo("for 30m");
    assertThat(ends(6, HALF_AN_HOUR, none, 3)).isEqualTo("15m each");
    assertThat(ends(6, HALF_AN_HOUR, none, 4)).isEqualTo("15m to 30m each");
    assertThat(ends(12, Optional.of(Duration.ofMinutes(1)), none, 1)).isEqualTo("5s each");
    assertThat(ends(24, Optional.of(Duration.ofMinutes(1)), none, 1)).isEqualTo("2.5s each");
    assertThat(ends(100, Optional.of(Duration.ofSeconds(1)), none, 1)).isEqualTo("0.1s each");
  }

  @Test
  void triesEndASearchAloneOrBesideATime() {
    var tries = Optional.of(10_000L);
    assertThat(ends(6, HALF_AN_HOUR, tries, 1))
        .isEqualTo("10,000 tries or 5m each, whichever ends first");
    assertThat(ends(1, HALF_AN_HOUR, tries, 1))
        .isEqualTo("10,000 tries or 30m, whichever ends first");
    assertThat(ends(6, Optional.empty(), Optional.of(1L), 2)).isEqualTo("1 try each");
  }

  @Test
  void withoutAnEndTheyTakeTurnsUntilTheFirstFind() {
    assertThat(ends(6, Optional.empty(), Optional.empty(), 1)).isEqualTo("in turn, " + UNTIL);
    assertThat(ends(6, Optional.empty(), Optional.empty(), 6)).isEqualTo(UNTIL);
    assertThat(ends(1, Optional.empty(), Optional.empty(), 1)).isEqualTo(UNTIL);
  }
}
