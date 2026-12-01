package spec;

// snippet: walkthrough-race
/** Check then execute: the check ignores what's reserved, so two orders can both pass it. */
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
