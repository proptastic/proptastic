package spec;

import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.step;
import static spec.DeskFollowsTheSpecTest.reserveSpec;
import static spec.DeskFollowsTheSpecTest.theDesk;

import org.junit.jupiter.api.Test;

/** "From code to design": the race the inherited desk shrank to, kept as an example. */
class KeepTheFixTest {
  // snippet: keep-the-fix
  @Test
  void theFixKeepsTheRaceOut() {
    var steps = theDesk(clock -> new ReservationDesk(80, 15, 100, clock));
    var race = forAll(steps).example(step("reserve", "A"), step("reserve", "B"));
    race.follows(reserveSpec());
  }
  // end snippet
}
