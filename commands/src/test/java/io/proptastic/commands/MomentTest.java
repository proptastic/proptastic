package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** proptastic-rs's moment tests: what's read, to the millisecond, and what isn't a moment. */
class MomentTest {
  @Test
  void aMomentIsReadToTheMillisecond() {
    assertThat(Moment.parse("1970-01-01T00:00:00Z")).contains(0L);
    assertThat(Moment.parse("1970-01-01T00:00:00.001Z")).contains(1L);
    assertThat(Moment.parse("2026-12-03T03:56:15.007Z")).contains(1_796_270_175_007L);
    assertThat(Moment.parse("2000-02-29T12:00:00.5Z")).contains(951_825_600_500L);
    assertThat(Moment.parse("2000-02-29T12:00:00.5009Z")).contains(951_825_600_500L);
    assertThat(Moment.parse("1969-12-31T23:59:59Z")).contains(-1_000L);
    assertThat(Moment.parse("2026-12-31T23:59:60Z")).as("a leap second").isPresent();
  }

  @Test
  void whatIsntAMomentInUtcIsNone() {
    for (var text :
        List.of(
            "",
            "2026-12-03",
            "2026-12-03T03:56:15",
            "2026-12-03T03:56:15+01:00",
            "2026-13-03T03:56:15Z",
            "2026-02-29T03:56:15Z",
            "2026-04-31T03:56:15Z",
            "2026-12-03T24:00:00Z",
            "2026-12-03T23:60:00Z",
            "2026-12-03T23:00:61Z",
            "2026-12-03T23:00:00.x1Z",
            "2026-12-03T23:00Z",
            "2026-12-03-01T23:00:00Z",
            "+2026-12-03T23:00:00Z")) {
      assertThat(Moment.parse(text)).as(text).isEmpty();
    }
  }
}
