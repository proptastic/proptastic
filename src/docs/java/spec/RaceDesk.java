package spec;

import java.time.InstantSource;

// snippet: race-desk
/**
 * Check then execute: the check forgets what's reserved, so two orders
 * can pass it at once.
 */
final class RaceDesk extends ReservationDesk {
  RaceDesk(long start, long quantity, long limit, InstantSource clock) {
    super(start, quantity, limit, clock);
  }

  @Override
  protected long held() {
    return position();
  }
}
// end snippet
