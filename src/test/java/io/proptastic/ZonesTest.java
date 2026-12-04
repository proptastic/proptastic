package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** zones() and .inZones(zones()): transitions as edges, folds, and the tzdb (decision 91). */
class ZonesTest {
  private static final ZoneId LONDON = ZoneId.of("Europe/London");

  @BeforeEach
  void freshly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.CORPUS, "off");
  }

  @AfterEach
  void asBefore() {
    System.clearProperty(Settings.REPLAY);
    System.clearProperty(Settings.CORPUS);
    System.clearProperty(Settings.DIR);
  }

  private static <T> List<T> drawn(Domain<T> domain, int tries) {
    var drawn = new ArrayList<T>();
    forAll(domain).tries(tries).seed(0x5eedL).check(drawn::add);
    return drawn;
  }

  private static <T> PropertyFailure failure(Domain<T> domain, Predicate<T> fails) {
    return assertThrows(
        PropertyFailure.class,
        () ->
            forAll(domain)
                .tries(2_000)
                .seed(0x5eedL)
                .check(
                    value -> {
                      if (fails.test(value)) {
                        throw new AssertionError("fails on " + value);
                      }
                    }));
  }

  /** Whether {@code time} is within an hour of one of its zone's transitions. */
  private static boolean nearATransition(ZonedDateTime time) {
    var rules = time.getZone().getRules();
    var at = time.toInstant();
    var next = rules.nextTransition(at.minus(Duration.ofHours(1)));
    return next != null && !next.getInstant().isAfter(at.plus(Duration.ofHours(1)));
  }

  @Test
  void zonesAreTheContractsListUtcFirst() {
    assertThat(ZoneDomain.ZONES.get(0)).isEqualTo(ZoneId.of("UTC"));
    assertThat(drawn(zones(), 500)).containsAll(ZoneDomain.ZONES);
    assertThat(failure(zones(), zone -> true).getMessage()).contains("value = UTC");
  }

  /**
   * About one try in five is an edge, a second, an hour or a day from a transition. Over 20 seeds,
   * 1,000 tries had 166 or more within a day of one, so 120 holds whatever the run's stream.
   */
  @Test
  void aZonesTransitionsAreEdges() {
    var zoned = dateTimes().inZones(elements(LONDON));
    var near = drawn(zoned, 1_000).stream().filter(ZonesTest::withinADayOfATransition).count();
    assertThat(near).isGreaterThan(120);
  }

  /** Whether {@code time} is within a day of one of its zone's transitions. */
  private static boolean withinADayOfATransition(ZonedDateTime time) {
    var at = time.toInstant();
    var next = time.getZone().getRules().nextTransition(at.minus(Duration.ofDays(1)));
    return next != null && !next.getInstant().isAfter(at.plus(Duration.ofDays(1)));
  }

  @Test
  void aFailureNearATransitionShrinksToTheOneNearestTheAnchorAndNamesTheTzdb() {
    var failure = failure(dateTimes().inZones(elements(LONDON)), ZonesTest::nearATransition);
    // London's transition nearest 2001-01-01 is 2000-10-29T01:00Z, found as an edge a second
    // before it, then left for the earliest wall time within the hour: 01:00 BST, 00:00Z
    assertThat(failure.getMessage())
        .contains("value = 2000-10-29T01:00+01:00[Europe/London]")
        .containsPattern("tzdb:\\s+" + ZoneDomain.tzdb());
  }

  @Test
  void aWallTimeAZoneRepeatsTakesTheLaterOffsetAsAChoice() {
    var repeated = LocalDateTime.of(2026, 10, 25, 1, 30);
    var zoned = dateTimes().atLeast(repeated).atMost(repeated).inZones(elements(LONDON));
    var offsets = drawn(zoned, 50).stream().map(ZonedDateTime::getOffset).distinct().toList();
    assertThat(offsets).hasSize(2);
    assertThat(failure(zoned, time -> true).getMessage()).contains("2026-10-25T01:30+01:00");
  }

  @Test
  void aPinAtTheLaterOffsetOfARepeatedWallTimeSaysSo() {
    var later = ZonedDateTime.of(LocalDateTime.of(2026, 10, 25, 1, 30), LONDON);
    assertThat(io.proptastic.core.Show.source(later.withLaterOffsetAtOverlap()))
        .contains(
            "ZonedDateTime.of(LocalDateTime.of(2026, 10, 25, 1, 30), ZoneId.of(\"Europe/London\"))"
                + ".withLaterOffsetAtOverlap()");
    assertThat(io.proptastic.core.Show.source(later).orElseThrow())
        .doesNotContain("withLaterOffsetAtOverlap");
  }

  @Test
  void fixedOffsetsNameNoTzdb() {
    assertThat(failure(dateTimes().inZones(offsets()), time -> true).getMessage())
        .doesNotContain("tzdb");
  }

  @Test
  void aCounterexampleSavedUnderAnotherTzdbSaysSo(@TempDir Path dir) throws Exception {
    System.setProperty(Settings.DIR, dir.toString());
    System.setProperty(Settings.REPLAY, "true");
    var zoned = dateTimes().inZones(zones());
    Runnable run =
        () ->
            forAll(zoned)
                .seed(0x5eedL)
                .check(
                    time -> {
                      if (ZoneDomain.region(time.getZone())) {
                        throw new AssertionError("in " + time.getZone());
                      }
                    });
    assertThrows(PropertyFailure.class, run::run);
    Path file;
    try (var files = Files.list(dir.resolve("counterexamples"))) {
      file = files.findFirst().orElseThrow();
    }
    var saved = Files.readString(file);
    assertThat(saved).endsWith("tzdb=" + ZoneDomain.tzdb() + "\n");
    Files.writeString(file, saved.replace("tzdb=" + ZoneDomain.tzdb(), "tzdb=1999z"));
    assertThat(assertThrows(PropertyFailure.class, run::run).getMessage())
        .contains("! saved under tzdb 1999z, replayed under " + ZoneDomain.tzdb());
  }
}
