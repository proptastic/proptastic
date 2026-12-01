package desk;

import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.longs;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.PropertyFailure;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The desk's decision agrees with the Lean model's {@code reserve}, whose theorems say an approved
 * order keeps what's held within the limit and only a breach is refused.
 */
class ReserveAgreesWithLeanTest {
  private static final Path DIR = Path.of(System.getProperty("walkthrough.dir", ".."));
  private static LeanModel lean;

  @BeforeAll
  static void start() {
    lean = LeanModel.start(DIR.resolve("lean/.lake/build/bin/trading-oracle"));
  }

  @AfterAll
  static void stop() {
    lean.close();
  }

  /**
   * Tries the desk's decision against the model's. The limit is drawn beside what's held, {@code
   * held + quantity + slack}, so the edge where the order exactly fills the limit comes up: drawn
   * apart, four numbers almost never meet there. Counts each outcome, and the edge.
   */
  private static int[] agreesWith(Desks desks, long seed) {
    var seen = new int[3];
    forAll(
            longs().atLeast(0).atMost(200),
            longs().atLeast(0).atMost(100),
            longs().atLeast(1).atMost(100),
            longs().atLeast(-3).atMost(3))
        .seed(seed)
        .tries(1000)
        .check(
            (position, reserved, quantity, slack) -> {
              long limit = Math.max(0, position + reserved + quantity + slack);
              var model = lean.reserve(position, reserved, quantity, limit);
              var desk = desks.make(position, quantity, limit);
              boolean approved = desk.canExecute(position + reserved, quantity);
              seen[model.approved() ? 0 : 1]++;
              seen[2] += slack == 0 ? 1 : 0;
              assertEquals(
                  model.approved(), approved, "the desk and the Lean model disagree on approving");
            });
    return seen;
  }

  /** How a test makes a desk: the design's, or one with a bug planted. */
  @FunctionalInterface
  interface Desks {
    ReservationDesk make(long start, long quantity, long limit);
  }

  @Test
  void theDeskAgreesWithTheModel() {
    var outcomes = agreesWith(ReservationDesk::new, 0x5eed);
    // the floor: each of the model's outcomes came up, and the edge, or agreement says little
    assertTrue(outcomes[0] > 0 && outcomes[1] > 0, "an outcome never came up");
    assertTrue(outcomes[2] > 0, "the edge, an order that exactly fills the limit, never came up");
    System.out.printf(
        "agreed with model Trading.reserve on 1,000 tries (outcomes approved %d · rejected %d; "
            + "edge held + quantity = limit %d; reserve_keeps_within, "
            + "reserve_rejects_only_breaches proved); model %.0f µs a try%n",
        outcomes[0], outcomes[1], outcomes[2], lean.nanos / 1e3 / lean.answers);
  }

  @Test
  void anOffByOneLimitIsCaught() {
    var failure =
        assertThrows(PropertyFailure.class, () -> agreesWith(OffByOneDesk::new, 0x5eed));
    System.out.println(failure.getMessage());
  }
}
