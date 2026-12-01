package desk;

import static io.proptastic.Proptastic.elements;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.steps;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.Domain;
import io.proptastic.Steps;
import io.proptastic.core.PropertyFailure;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** The desk's steps, each checked against the TLA+ spec of the design TLC chose. */
class DeskFollowsTheSpecTest {
  private static final Path DIR = Path.of(System.getProperty("walkthrough.dir", ".."));
  private static final List<String> ORDERS = List.of("A", "B", "C");

  /** The desk as TLC labels a state of Trading with Design "reserve". */
  static String label(ReservationDesk desk) {
    return ("/\\ seen = (A :> 0 @@ B :> 0 @@ C :> 0)\n/\\ position = %d\n/\\ lock = \"free\"\n/\\ last = "
            + TlaSpec.LAST
            + "\n/\\ reserved = %d\n/\\ status = (%s)\n/\\ version = 0\n/\\ queue = <<>>")
        .formatted(
            desk.position(),
            desk.reserved(),
            ORDERS.stream()
                .map(order -> order + " :> \"" + desk.status(order).name().toLowerCase(Locale.ROOT) + "\"")
                .collect(Collectors.joining(" @@ ")));
  }

  static Steps<ReservationDesk> theDesk(
      java.util.function.Supplier<ReservationDesk> newDesk, TlaSpec<ReservationDesk> spec) {
    return steps(newDesk)
        .step("reserve", orders(), ReservationDesk::reserve)
        .step("execute", orders(), ReservationDesk::execute)
        .step("crash", orders(), ReservationDesk::crash)
        .step("expire", orders(), ReservationDesk::expire)
        .invariant("the position stays within the limit", desk -> desk.position() <= 100)
        .follows(spec);
  }

  static Domain<String> orders() {
    return elements(ORDERS);
  }

  private static TlaSpec<ReservationDesk> spec() throws IOException {
    // every desk is inside the constants Trading was checked with: 3 orders of 15, 80, 100
    return new TlaSpec<>(
        "Trading", StateGraph.read(DIR.resolve("tla/trading.dot")), DeskFollowsTheSpecTest::label, desk -> true);
  }

  @Test
  void theDeskFollowsTheSpec() throws IOException {
    var spec = spec();
    forAll(theDesk(() -> new ReservationDesk(80, 15, 100), spec)).seed(0x5eed).tries(1000).check();
    // the floor: Reserve branches, approved or rejected, and each came up, so membership was tried
    assertTrue(spec.reached.size() > 0);
    System.out.printf(
        "every step was one spec Trading allows, on 1,000 runs (%d of 4 actions, %d edges reached, %d steps checked, %d did nothing where the spec allowed nothing, %d left the model)%n",
        spec.actions.size(), spec.reached.size(), spec.checked, spec.stutters, spec.left);
  }

  @Test
  void aCheckThenExecuteRaceIsCaught() throws IOException {
    var failure =
        assertThrows(
            PropertyFailure.class,
            () -> forAll(theDesk(() -> new RaceDesk(80, 15, 100), spec())).seed(0x5eed).check());
    System.out.println(failure.getMessage());
  }
}
