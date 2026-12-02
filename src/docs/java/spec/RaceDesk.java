package spec;

// snippet: race-desk
/**
 * Check then execute: the check forgets what's reserved, so two orders
 * can pass it at once.
 */
final class RaceDesk extends ReservationDesk {
  RaceDesk(long start, long quantity, long limit) {
    super(start, quantity, limit);
  }

  @Override
  protected long held() {
    return position();
  }
}
// end snippet
