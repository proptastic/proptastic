package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/** Which property a worker searches next and for how long, as proptastic-rs's turns hold it. */
class TurnsTest {
  private static final Duration HOUR = Duration.ofHours(1);
  private static final Turns.Time ENDLESS = new Turns.Time(Optional.empty(), false);
  private static final Turns.Time COUNTED = new Turns.Time(Optional.empty(), true);

  private static Turns.Time left(Duration left) {
    return new Turns.Time(Optional.of(left), false);
  }

  private static Duration minutes(long minutes) {
    return Duration.ofMinutes(minutes);
  }

  @Test
  void aPropertyThatEndsEarlyLeavesItsTimeToThoseStillToSearch() {
    var searched = left(HOUR).after(minutes(15), Turns.Went.TO_ITS_END, minutes(15));
    assertThat(searched.share(3)).contains(minutes(15));
    var found = searched.after(minutes(15), Turns.Went.OVER, minutes(5));
    assertThat(found.share(2)).contains(minutes(20));
    // one stopped past its share took no more than it from the others
    var overran = searched.after(minutes(15), Turns.Went.OVER, minutes(40));
    assertThat(overran.share(2)).contains(minutes(15));
  }

  @Test
  void whatTheLastLeavesGoesToThoseThatFoundNothingWhenItsWorthASearch() {
    assertThat(left(Duration.ofSeconds(3)).goesOn(3)).isTrue();
    assertThat(left(Duration.ofMillis(2_999)).goesOn(3)).isFalse();
    assertThat(left(HOUR).goesOn(0)).isFalse();
    assertThat(new Turns.Time(Optional.of(HOUR), true).goesOn(3)).isFalse();
    assertThat(COUNTED.goesOn(3)).isFalse();
    assertThat(ENDLESS.goesOn(3)).isTrue();
    assertThat(ENDLESS.goesOn(0)).isFalse();
  }

  /** The names searched, in order, each with its share in minutes. */
  private static List<String> searched(
      List<String> jobs, Turns.Time time, Function<String, Turns.Went> went) {
    var said = new ArrayList<String>();
    Turns.turns(
        jobs,
        time,
        () -> said.size() > 5,
        (job, share) -> {
          said.add(job + " " + share.map(Duration::toMinutes).orElse(0L));
          return went.apply(job);
        });
    return said;
  }

  @Test
  void thePropertiesGoOnPastOneThatEndedUntilTheTimeIsSpent() {
    Function<String, Turns.Went> found =
        job -> job.equals("b") ? Turns.Went.OVER : Turns.Went.TO_ITS_END;
    var two = List.of("a", "b");
    // b's 20 minutes go to c; none is left to search again with
    assertThat(searched(List.of("a", "b", "c"), left(HOUR), found))
        .containsExactly("a 20", "b 20", "c 39");
    // b was the last: its time goes back to a
    assertThat(searched(two, left(HOUR), found)).containsExactly("a 30", "b 30", "a 29");
    assertThat(searched(two, COUNTED, found)).containsExactly("a 0", "b 0");
    // without an end, the one that failed isn't searched again, and the rest are until stopped
    assertThat(searched(two, ENDLESS, found))
        .containsExactly("a 1", "b 1", "a 1", "a 1", "a 1", "a 1");
  }
}
