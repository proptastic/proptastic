package spec;

import static io.proptastic.Proptastic.forAll;
import static spec.DeskFollowsTheSpecTest.reserveSpec;
import static spec.DeskFollowsTheSpecTest.theDesk;
import static spec.ReserveStep.reserve;

import org.junit.jupiter.api.Test;

/** "From code to design": the race the inherited desk shrank to, kept as an example. */
class KeepTheFixTest {
  // snippet: keep-the-fix
  @Test
  void theFixKeepsTheRaceOut() {
    var steps = theDesk(clock -> new ReservationDesk(80, 15, 100, clock));
    forAll(steps)
        .example(reserve("A"), reserve("B")) // the race, pinned
        .seed(0x5eed)
        .follows(reserveSpec());
  }
  // end snippet
}
