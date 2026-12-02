package spec;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;

/** A clock that stands still until a test moves it on: time passing is a step the test takes. */
final class ManualClock implements InstantSource {
  private Instant now = Instant.parse("2026-12-01T09:00:00Z");

  @Override
  public Instant instant() {
    return now;
  }

  void advance(Duration time) {
    now = now.plus(time);
  }
}
